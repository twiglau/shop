package org.twiglau.shop.productprovider.service.impl;

import com.google.gson.Gson;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.twiglau.shop.common.exception.LockStockException;
import org.twiglau.shop.common.mapper.BaseCatalog2Mapper;
import org.twiglau.shop.common.mapper.BaseCatalog3Mapper;
import org.twiglau.shop.common.mapper.SkuAttrValueMapper;
import org.twiglau.shop.common.mapper.SkuImageMapper;
import org.twiglau.shop.common.mapper.SkuInfoMapper;
import org.twiglau.shop.common.mapper.SkuSaleAttrValueMapper;
import org.twiglau.shop.common.mapper.WareOrderTaskDetailMapper;
import org.twiglau.shop.common.mapper.WareOrderTaskMapper;
import org.twiglau.shop.common.mapper.custom.SkuInfoCustomMapper;
import org.twiglau.shop.common.mapper.custom.WareSkuCustomMapper;
import org.twiglau.shop.common.pojo.*;
import org.twiglau.shop.common.service.ISKUService;
import org.twiglau.shop.common.utils.RedisUtils;
import org.twiglau.shop.common.vo.OrderItem;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SKUServiceImpl implements ISKUService {

    private static final Logger log = LoggerFactory.getLogger(SKUServiceImpl.class);

    private final SkuInfoMapper skuInfoMapper;
    private final SkuImageMapper skuImageMapper;
    private final SkuAttrValueMapper skuAttrValueMapper;
    private final SkuSaleAttrValueMapper skuSaleAttrValueMapper;
    private final SkuInfoCustomMapper skuInfoCustomMapper;
    private final WareSkuCustomMapper wareSkuCustomMapper;
    private final WareOrderTaskMapper wareOrderTaskMapper;
    private final WareOrderTaskDetailMapper wareOrderTaskDetailMapper;
    private final BaseCatalog2Mapper baseCatalog2Mapper;
    private final BaseCatalog3Mapper baseCatalog3Mapper;
    private final RedisUtils redisUtils;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveSkuInfo(SkuInfo skuInfo) {
        if (skuInfo == null) {
            return;
        }
        // 1. sku 基本信息：有 id 走更新，无 id 走新增（与 SPU 保存保持一致）
        if (skuInfo.getId() == null) {
            skuInfoMapper.insertSelective(skuInfo);
        } else {
            skuInfoMapper.updateByPrimaryKeySelective(skuInfo);
        }
        Long skuId = skuInfo.getId();

        // 2. sku 图片：有 id 走更新，无 id 走新增，并统一挂到当前 sku 下
        List<SkuImage> imageList = skuInfo.getSkuImageList();
        if (imageList != null) {
            for (SkuImage skuImage : imageList) {
                if (skuImage == null) {
                    continue;
                }
                skuImage.setSkuId(skuId);
                if (skuImage.getId() == null) {
                    skuImageMapper.insertSelective(skuImage);
                } else {
                    skuImageMapper.updateByPrimaryKeySelective(skuImage);
                }
            }
        }

        // 3. sku 基本属性值
        List<SkuAttrValue> attrValueList = skuInfo.getSkuAttrValueList();
        if (attrValueList != null) {
            for (SkuAttrValue skuAttrValue : attrValueList) {
                if (skuAttrValue == null) {
                    continue;
                }
                skuAttrValue.setSkuId(skuId);
                if (skuAttrValue.getId() == null) {
                    skuAttrValueMapper.insertSelective(skuAttrValue);
                } else {
                    skuAttrValueMapper.updateByPrimaryKeySelective(skuAttrValue);
                }
            }
        }

        // 4. sku 销售属性值
        List<SkuSaleAttrValue> saleAttrValueList = skuInfo.getSkuSaleAttrValueList();
        if (saleAttrValueList != null) {
            for (SkuSaleAttrValue skuSaleAttrValue : saleAttrValueList) {
                if (skuSaleAttrValue == null) {
                    continue;
                }
                skuSaleAttrValue.setSkuId(skuId);
                if (skuSaleAttrValue.getId() == null) {
                    skuSaleAttrValueMapper.insertSelective(skuSaleAttrValue);
                } else {
                    skuSaleAttrValueMapper.updateByPrimaryKeySelective(skuSaleAttrValue);
                }
            }
        }
        // 说明：这里只做新增/更新，不删除前端未提交的旧图片或旧属性值。
    }

    @Override
    public SkuInfo findBySkuInfoId(Integer skuInfoId) {
        if (skuInfoId == null) {
            return null;
        }

        String key = "sku:" + skuInfoId + ":info";
        String lockKey = "sku:" + skuInfoId + ":lock";
        // 抢锁失败最多重试 3 次，避免无限递归导致栈溢出或请求一直挂起
        int maxRetry = 3;

        for (int attempt = 0; attempt <= maxRetry; attempt++) {
            // 1. 每次循环先查缓存：等待锁期间可能已被其他线程回填
            String cached = redisUtils.get(key);
            if (cached != null) {
                return new Gson().fromJson(cached, SkuInfo.class);
            }

            // 2. 缓存未命中才抢锁：UUID 作为持锁标识，5 秒自动过期防死锁
            String currentThreadLock = UUID.randomUUID().toString();
            boolean isLock = redisUtils.setNX(lockKey, currentThreadLock, 5, TimeUnit.SECONDS);

            if (!isLock) {
                if (attempt == maxRetry) {
                    return null;
                }
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return null;
                }
                continue;
            }

            try {
                SkuInfo skuInfo = skuInfoMapper.selectByPrimaryKey(skuInfoId.longValue());

                if (skuInfo == null) {
                    // 3. 防穿透：库里也没有，缓存空值 5 分钟
                    redisUtils.set(key, new Gson().toJson(null), 5, TimeUnit.MINUTES);
                    return null;
                }

                // 4. 回填子表数据
                SkuImageExample imageExample = new SkuImageExample();
                imageExample.createCriteria().andSkuIdEqualTo(skuInfoId.longValue());
                skuInfo.setSkuImageList(skuImageMapper.selectByExample(imageExample));

                SkuSaleAttrValueExample valueExample = new SkuSaleAttrValueExample();
                valueExample.createCriteria().andSkuIdEqualTo(skuInfoId.longValue());
                skuInfo.setSkuSaleAttrValueList(skuSaleAttrValueMapper.selectByExample(valueExample));

                // 5. 防雪崩：随机 60~301 秒过期，避免大批缓存同时失效
                redisUtils.set(key, new Gson().toJson(skuInfo),
                        ThreadLocalRandom.current().nextInt(241) + 60, TimeUnit.SECONDS);
                return skuInfo;
            } finally {
                // 6. Lua 保证「判断是不是自己的锁 + 删除」是原子操作；返回 1 表示删除成功、0 表示锁已失效/不属于自己
                Long released = redisUtils.execLuaScript(
                        "if redis.call('get',KEYS[1])==ARGV[1] then return redis.call('del',KEYS[1]) else return 0 end",
                        Long.class,
                        Collections.singletonList(lockKey),
                        currentThreadLock);
                if (released == null || released == 0L) {
                    // 锁已过期或被其他线程持有：本次解锁未删除任何 key，记 debug 便于排查慢查询/锁超时
                    log.debug("sku 缓存锁无需释放或已失效, lockKey={}", lockKey);
                }
            }
        }
        return null;
    }

    @Override
    public Map<String, Long> findSkuSaleAttrValuesBySpuId(Long spuId) {
        Map<String, Long> result = new HashMap<>();
        if (spuId == null) {
            return result;
        }

        // SQL 已按 skuId 分组，每个 SkuInfo 带 skuSaleAttrValueList（含 saleAttrValueId）
        // key = 该 sku 的全部属性值 id 去重升序后用 # 拼接（如 328#331），value = skuId
        // 与 selectSkuIdByValueIds 的入参格式一致，前端选中属性值后可直接查此 map
        List<SkuInfo> skuInfoList = skuInfoCustomMapper.selectSkuSaleAttrValuesBySpuId(spuId);
        for (SkuInfo skuInfo : skuInfoList) {
            if (skuInfo == null || skuInfo.getId() == null || skuInfo.getSkuSaleAttrValueList() == null) {
                continue;
            }
            String valueKey = skuInfo.getSkuSaleAttrValueList().stream()
                    .filter(Objects::nonNull)
                    .map(SkuSaleAttrValue::getSaleAttrValueId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .sorted()
                    .map(String::valueOf)
                    .collect(Collectors.joining("#"));
            if (valueKey.isEmpty()) {
                continue;
            }
            result.put(valueKey, skuInfo.getId());
        }
        return result;
    }

    @Override
    public List<SkuInfo> findAll(Long catalog3Id) {
        if (catalog3Id == null) {
            return Collections.emptyList();
        }
        // 1. 查基本列表（按 id 倒序，保证返回顺序稳定）
        SkuInfoExample infoExample = new SkuInfoExample();
        infoExample.createCriteria().andCatalog3IdEqualTo(catalog3Id);
        infoExample.setOrderByClause("id desc");
        List<SkuInfo> skuInfoList = skuInfoMapper.selectByExample(infoExample);
        if (skuInfoList.isEmpty()) {
            return skuInfoList;
        }

        List<Long> skuIds = skuInfoList.stream()
                .map(SkuInfo::getId)
                .collect(Collectors.toList());

        // 2. 一次性查出这些 sku 的全部基本属性值
        SkuAttrValueExample valueExample = new SkuAttrValueExample();
        valueExample.createCriteria().andSkuIdIn(skuIds);
        List<SkuAttrValue> attrValues = skuAttrValueMapper.selectByExample(valueExample);

        // 3. 按 skuId 分组，再回填；没有属性值的 sku 复用同一个空列表
        Map<Long, List<SkuAttrValue>> attrValuesBySkuId = attrValues.stream()
                .collect(Collectors.groupingBy(SkuAttrValue::getSkuId));

        skuInfoList.forEach(skuInfo -> skuInfo.setSkuAttrValueList(
                attrValuesBySkuId.getOrDefault(skuInfo.getId(), Collections.emptyList())));

        return skuInfoList;
    }

    @Override
    public List<SkuInfo> findHomeSkuList(int limit) {
        int size = limit <= 0 ? 12 : limit;
        SkuInfoExample infoExample = new SkuInfoExample();
        infoExample.setOrderByClause("id asc");
        List<SkuInfo> all = skuInfoMapper.selectByExample(infoExample);
        return all.size() > size ? all.subList(0, size) : all;
    }

    @Override
    public List<SkuInfo> searchSku(String keyword, Integer catalog1Id, Integer catalog2Id, Long catalog3Id) {
        SkuInfoExample infoExample = new SkuInfoExample();
        SkuInfoExample.Criteria criteria = infoExample.createCriteria();

        if (StringUtils.hasText(keyword)) {
            criteria.andSkuNameLike("%" + keyword.trim() + "%");
        }

        // 分类条件逐级下钻成 catalog3Id 集合；都没传时按全量商品处理
        List<Long> catalog3Ids = resolveCatalog3Ids(catalog1Id, catalog2Id, catalog3Id);
        if (catalog3Ids != null) {
            if (catalog3Ids.isEmpty()) {
                return Collections.emptyList();
            }
            criteria.andCatalog3IdIn(catalog3Ids);
        }

        infoExample.setOrderByClause("id asc");
        return skuInfoMapper.selectByExample(infoExample);
    }

    /**
     * 把页面传入的一/二/三级分类解析为三级分类 id 集合。
     * 返回 null 表示没有任何分类条件（不限分类）；空集合表示选中的分类下没有三级分类。
     */
    private List<Long> resolveCatalog3Ids(Integer catalog1Id, Integer catalog2Id, Long catalog3Id) {
        if (catalog3Id != null) {
            return Collections.singletonList(catalog3Id);
        }
        if (catalog2Id != null) {
            BaseCatalog3Example catalog3Example = new BaseCatalog3Example();
            catalog3Example.createCriteria().andCatalog2IdEqualTo(catalog2Id.longValue());
            return baseCatalog3Mapper.selectByExample(catalog3Example).stream()
                    .map(BaseCatalog3::getId)
                    .collect(Collectors.toList());
        }
        if (catalog1Id != null) {
            BaseCatalog2Example catalog2Example = new BaseCatalog2Example();
            catalog2Example.createCriteria().andCatalog1IdEqualTo(catalog1Id);
            List<Long> catalog2Ids = baseCatalog2Mapper.selectByExample(catalog2Example).stream()
                    .map(BaseCatalog2::getId)
                    .map(Integer::longValue)
                    .collect(Collectors.toList());
            if (catalog2Ids.isEmpty()) {
                return Collections.emptyList();
            }
            BaseCatalog3Example catalog3Example = new BaseCatalog3Example();
            catalog3Example.createCriteria().andCatalog2IdIn(catalog2Ids);
            return baseCatalog3Mapper.selectByExample(catalog3Example).stream()
                    .map(BaseCatalog3::getId)
                    .collect(Collectors.toList());
        }
        return null;
    }

    @Override
    public String selectSkuIdByValueIds(Long spuId, List<Long> saleAttrValueIds) {
        if (saleAttrValueIds == null || saleAttrValueIds.isEmpty()) {
            return null;
        }

        // 去重 + 升序，保证与 SQL 中 GROUP_CONCAT(... ORDER BY ...) 的拼接结果一致
        String valueKey = saleAttrValueIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .map(String::valueOf)
                .collect(Collectors.joining("#"));

        if (valueKey.isEmpty()) {
            return null;
        }
        return skuInfoCustomMapper.selectBySaleAttrValueIds(spuId, valueKey);
    }

    @Override
    public BigDecimal findPriceBySkuId(Long skuId) {
        if (skuId == null) {
            return null;
        }
        SkuInfo skuInfo = skuInfoMapper.selectByPrimaryKey(skuId);
        if (skuInfo == null || skuInfo.getPrice() == null) {
            return null;
        }
        // BigDecimal.valueOf(double) 走 Double.toString，避免 new BigDecimal(double) 的二进制精度误差
        return BigDecimal.valueOf(skuInfo.getPrice());
    }

    @Override
    public Map<Long, BigDecimal> findPriceMap(List<Long> skuIds) {
        Map<Long, BigDecimal> priceMap = new HashMap<>();
        if (skuIds == null || skuIds.isEmpty()) {
            return priceMap;
        }
        List<Long> distinctIds = skuIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        if (distinctIds.isEmpty()) {
            return priceMap;
        }
        // 一条 SQL 按主键批量查，避免逐个 selectByPrimaryKey 的 N+1
        SkuInfoExample example = new SkuInfoExample();
        example.createCriteria().andIdIn(distinctIds);
        List<SkuInfo> skuInfos = skuInfoMapper.selectByExample(example);
        if (skuInfos == null) {
            return priceMap;
        }
        for (SkuInfo skuInfo : skuInfos) {
            if (skuInfo != null && skuInfo.getId() != null && skuInfo.getPrice() != null) {
                priceMap.put(skuInfo.getId(), BigDecimal.valueOf(skuInfo.getPrice()));
            }
        }
        return priceMap;
    }

    @Override
    public Map<Long, Boolean> getSkuStock(List<Long> skuIds) {
        Map<Long, Boolean> stockMap = new HashMap<>();
        if (skuIds == null || skuIds.isEmpty()) {
            return stockMap;
        }

        // 默认全部无货，保证每个入参 skuId 都有返回值，调用方取 map.get 不会拿到 null
        skuIds.forEach(skuId -> stockMap.put(skuId, false));

        // 一条 SQL 聚合出每个 sku 的可用库存（多仓库自动累加），没有记录的 sku 不会返回
        List<Map<String, Object>> stockRows = wareSkuCustomMapper.getSkuStockBatch(skuIds);
        for (Map<String, Object> row : stockRows) {
            Object skuIdValue = row.get("skuId");
            Object availableValue = row.get("available");
            if (skuIdValue == null || availableValue == null) {
                continue;
            }
            Long skuId = ((Number) skuIdValue).longValue();
            stockMap.put(skuId, ((Number) availableValue).doubleValue() > 0);
        }

        return stockMap;
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void orderLockStock(List<OrderItem> orderItemList) throws LockStockException {
        if (orderItemList == null || orderItemList.isEmpty()) {
            return;
        }

        // 1. 先建库存锁定工作单，供后续关单/超时解锁时使用；任意购物项失败时随事务一起回滚。
        // 取第一个购物项的订单信息作为工作单头信息。
        OrderItem first = orderItemList.get(0);
        WareOrderTask task = new WareOrderTask();
        task.setOrderSn(first.getOrderSn());
        task.setOrderId(first.getOrderId());
        task.setTaskStatus("1"); // 1=已锁定，待解锁
        wareOrderTaskMapper.insertSelective(task);
        Long taskId = task.getId();

        // 2. 逐购物项锁定：查该 sku 的所有仓库，逐个用原子 UPDATE 尝试，成功即写明细并跳出。
        for (OrderItem item : orderItemList) {
            if (item == null || item.getSkuId() == null || item.getNumber() == null || item.getNumber() <= 0) {
                continue;
            }

            // 查该 sku 的所有仓库，逐个尝试锁定
            WareSkuExample wareSkuExample = new WareSkuExample();
            wareSkuExample.createCriteria().andSkuIdEqualTo(item.getSkuId());
            List<WareSku> wareSkuList = wareSkuCustomMapper.selectByExample(wareSkuExample);
            boolean locked = false;
            for (WareSku wareSku : wareSkuList) {
                if (wareSku == null || wareSku.getId() == null) {
                    continue;
                }
                // 原子锁库存：影响行数 > 0 表示这个仓库锁定成功
                if (wareSkuCustomMapper.lockStock(item.getSkuId(), wareSku.getWarehouseId(), item.getNumber()) > 0) {
                    // 写工作单明细，记录锁在哪个仓库、锁了几件
                    WareOrderTaskDetail detail = new WareOrderTaskDetail();
                    detail.setTaskId(taskId);
                    detail.setSkuId(item.getSkuId());
                    detail.setSkuNums(item.getNumber());
                    detail.setWareId(wareSku.getWarehouseId());
                    detail.setLockStatus(1);
                    wareOrderTaskDetailMapper.insertSelective(detail);
                    locked = true;
                    break;
                }
            }
            if (!locked) {
                throw new LockStockException("skuId:" + item.getSkuId() + "锁定失败");
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public void orderUnlockStock(Long orderId) {
        if (orderId == null) {
            return;
        }

        // 1. 按订单号找到库存锁定工作单（一单可能有多张工作单，逐张处理）
        WareOrderTaskExample taskExample = new WareOrderTaskExample();
        taskExample.createCriteria().andOrderIdEqualTo(orderId);
        List<WareOrderTask> tasks = wareOrderTaskMapper.selectByExample(taskExample);
        if (tasks == null || tasks.isEmpty()) {
            return;
        }

        for (WareOrderTask task : tasks) {
            if (task == null || task.getId() == null) {
                continue;
            }

            // 2. 查该工作单下的所有明细
            WareOrderTaskDetailExample detailExample = new WareOrderTaskDetailExample();
            detailExample.createCriteria().andTaskIdEqualTo(task.getId());
            List<WareOrderTaskDetail> details = wareOrderTaskDetailMapper.selectByExample(detailExample);
            if (details == null || details.isEmpty()) {
                continue;
            }

            for (WareOrderTaskDetail detail : details) {
                if (detail == null || detail.getId() == null || detail.getSkuId() == null
                        || detail.getWareId() == null || detail.getSkuNums() == null) {
                    continue;
                }

                // 3. 幂等核心：原子地把 lock_status 从 1 改成 2，只有改成功的这次才去解锁库存。
                // 重复消息进来时状态已是 2，条件不匹配，影响行数为 0，直接跳过。
                WareOrderTaskDetail toUpdate = new WareOrderTaskDetail();
                toUpdate.setLockStatus(2); // 2=已解锁
                WareOrderTaskDetailExample cond = new WareOrderTaskDetailExample();
                cond.createCriteria().andIdEqualTo(detail.getId()).andLockStatusEqualTo(1);
                int changed = wareOrderTaskDetailMapper.updateByExampleSelective(toUpdate, cond);
                if (changed == 0) {
                    continue;
                }

                // 4. 扣减已锁定数量；返回 0 说明数据异常（锁定数不足），抛异常让整个事务回滚，
                // 明细状态也跟着回到 1，不会出现「状态已解锁但库存没减」的不一致。
                int unlocked = wareSkuCustomMapper.releaseStock(detail.getSkuId(), detail.getWareId(), detail.getSkuNums());
                if (unlocked == 0) {
                    throw new IllegalStateException("解锁失败：skuId=" + detail.getSkuId()
                            + " 仓库=" + detail.getWareId() + " 已锁定数量不足");
                }
            }

            // 5. 整张工作单处理完，更新头状态为已解锁
            WareOrderTask taskToUpdate = new WareOrderTask();
            taskToUpdate.setTaskStatus("2"); // 2=已解锁
            WareOrderTaskExample taskCond = new WareOrderTaskExample();
            taskCond.createCriteria().andIdEqualTo(task.getId());
            wareOrderTaskMapper.updateByExampleSelective(taskToUpdate, taskCond);
        }
    }
}
