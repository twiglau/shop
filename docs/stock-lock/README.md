# SKU 库存锁定与解锁：两个操作详解

本文对应 `shop-product-provider` 中的两个方法：

| 操作 | 方法 | HTTP 入口 | 触发时机 |
| --- | --- | --- | --- |
| 锁定库存 | `SKUServiceImpl.orderLockStock(List<OrderItem>)` | `POST /shop/product/orderLockStock` | 下单 |
| 解锁库存 | `SKUServiceImpl.orderUnlockStock(Long orderId)` | `POST /shop/product/orderUnlockStock?orderId=` | 关单 / 超时未支付 |

核心思想一句话：**库存的加减判断都放进数据库的一条原子 `UPDATE`，Java 侧不把库存读到内存里算；再用一张「工作单」记录锁在哪个仓库、锁了几件，解锁时凭它还原；用明细上的一个状态字段做幂等闸门。**

---

## 1. 涉及的三张表

### 1.1 表结构

```sql
-- 工作单（头）：记「哪个订单」「整体进度」
CREATE TABLE `ware_order_task` (
  `id`          BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `order_sn`    VARCHAR(200)   COMMENT '订单号',
  `order_id`    BIGINT         COMMENT '订单编号',      -- 解锁入口
  `task_status` VARCHAR(100)   COMMENT '任务状态',      -- 1=已锁定 2=已解锁
  `ware_id`     BIGINT         COMMENT '仓库编号',
  `create_time` DATETIME       COMMENT '创建时间',
  -- 另有 consignee / consignee_tel / delivery_address / order_comment /
  --     payment_way / order_body / tracking_no / task_comment 等冗余字段
  PRIMARY KEY (`id`),
  KEY `idx_order_id` (`order_id`),
  KEY `idx_ware_id`  (`ware_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='WareOrderTask';

-- 工作单明细：记「哪个 sku 锁在哪个仓库、锁了几件」
CREATE TABLE `ware_order_task_detail` (
  `id`          BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `sku_id`      BIGINT      COMMENT 'sku_id',
  `sku_name`    VARCHAR(200) COMMENT 'sku名称',
  `sku_nums`    INT         COMMENT '购买个数',
  `task_id`     BIGINT      COMMENT '工作单编号',      -- → ware_order_task.id
  `ware_id`     BIGINT      COMMENT '仓库id',          -- 解锁时定位仓库
  `lock_status` INT         COMMENT '锁定状态',        -- 1=已锁定 2=已解锁（幂等闸门）
  PRIMARY KEY (`id`),
  KEY `idx_sku_id`  (`sku_id`),
  KEY `idx_task_id` (`task_id`),
  KEY `idx_ware_id` (`ware_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='WareOrderTaskDetail';

-- 仓库库存：唯一被改动的实体
CREATE TABLE `ware_sku` (
  `id`           BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `sku_id`       BIGINT       COMMENT 'skuid',
  `warehouse_id` BIGINT       COMMENT '仓库id',
  `stock`        INT          COMMENT '库存数',        -- 总库存（不变）
  `stock_name`   VARCHAR(100) COMMENT '存货名称',
  `stock_locked` INT          COMMENT '已锁定数量',    -- 唯一被两条 SQL 修改的列
  PRIMARY KEY (`id`),
  KEY `idx_sku_id`      (`sku_id`),
  KEY `idx_warehouse_id` (`warehouse_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='WareSku';
```

### 1.2 三表关系

```
ware_order_task (工作单头)  1 ─────< N  ware_order_task_detail (明细)
        │  id                              │  task_id  → 头.id
        │  order_id（解锁入口）             │  (sku_id, ware_id)
        │  task_status 1→2                  │  lock_status 1→2（幂等闸门）
        │                                   │
        │                                   └──逻辑关联──> ware_sku (sku_id, warehouse_id)
        │                                                      │
        └──────────────────────────────────────────────────────┘
                     两条原子 UPDATE 只改 ware_sku.stock_locked
```

用 mermaid 表示：

```mermaid
erDiagram
    WARE_ORDER_TASK ||--o{ WARE_ORDER_TASK_DETAIL : "task_id"
    WARE_ORDER_TASK {
        bigint id PK
        bigint order_id "解锁入口"
        varchar order_sn
        varchar task_status "1已锁定 2已解锁"
    }
    WARE_ORDER_TASK_DETAIL {
        bigint id PK
        bigint task_id FK
        bigint sku_id
        bigint ware_id "锁在哪个仓库"
        int sku_nums "件数"
        int lock_status "1已锁定 2已解锁"
    }
    WARE_SKU {
        bigint id PK
        bigint sku_id
        bigint warehouse_id
        int stock "总库存"
        int stock_locked "已锁定"
    }
    WARE_ORDER_TASK_DETAIL }o..o{ WARE_SKU : "(sku_id, ware_id) 逻辑关联，无物理外键"
```

**注意**：三张表之间没有数据库层面的外键约束，关系完全由 Java 代码维护。这也是为什么事务和幂等必须在服务层显式处理。

### 1.3 各表职责

| 表 | 职责 | 谁写 | 谁读 |
| --- | --- | --- | --- |
| `ware_order_task` | 记录「哪个订单发起过锁库存」，以及整体进度 | 锁定时 insert，解锁时 update 头状态 | 解锁时按 `order_id` 反查 |
| `ware_order_task_detail` | 记录「每个购物项锁在哪个仓库、几件」，是解锁的依据 | 锁定成功一条写一条 | 解锁时按 `task_id` 取出逐条还原 |
| `ware_sku` | 真正表示库存，只有一个 `stock_locked` 计数会被改 | 两条原子 SQL | 下单前判断可用量 |

`stock - stock_locked` = 可用库存。锁定是加 `stock_locked`，解锁是减 `stock_locked`，`stock` 本身始终不变。

---

## 2. 两条原子 SQL（核心）

两条 SQL 都在 `common/src/main/resources/mapper/custom/WareSkuCustomMapper.xml`，方法在 `WareSkuCustomMapper.java`。

### 2.1 锁定

```xml
<update id="lockStock">
    UPDATE ware_sku
    SET stock_locked = stock_locked + #{num}
    WHERE sku_id = #{skuId}
      AND warehouse_id = #{wareId}
      AND stock - stock_locked &gt;= #{num}
</update>
```

```java
/** 返回影响行数：1=锁定成功，0=库存不足或仓库不存在 */
int lockStock(@Param("skuId") Long skuId, @Param("wareId") Long wareId, @Param("num") Integer num);
```

守卫条件 `stock - stock_locked >= num` 和加法在同一条 UPDATE 里，由 InnoDB 行锁保证：两个并发请求同时锁同一行，后一个必须等前一个提交后再执行，看到的是最新的 `stock_locked`，不会超卖。

### 2.2 解锁

```xml
<update id="releaseStock">
    UPDATE ware_sku
    SET stock_locked = IFNULL(stock_locked, 0) - #{num}
    WHERE sku_id = #{skuId}
      AND warehouse_id = #{wareId}
      AND IFNULL(stock_locked, 0) &gt;= #{num}
</update>
```

```java
/** 返回影响行数：1=解锁成功，0=已锁定数量不足或记录不存在 */
int releaseStock(@Param("skuId") Long skuId, @Param("wareId") Long wareId, @Param("num") Integer num);
```

三个设计点：

1. **下限判断 `>= num`**：防止解锁数量大于已锁数量，把 `stock_locked` 减成负数。负数会让 `stock - stock_locked` 比真实库存大，等于凭空造出可售库存。
2. **IFNULL**：`stock_locked` 建表时是可空 `INT`，若为 NULL，`NULL - num` 仍是 NULL，解锁会静默失败；`IFNULL(...,0)` 消除这个隐患。
3. **返回 int 而非 void**：调用方据此判断是否成功，才能在异常时回滚。

### 2.3 为什么不 Java 里查出来再算

shop-a 的原始写法是：先 `select` 出 `WareSku`，在 Java 里判断 `stockLocked + num <= stock`，再 `updateByPrimaryKeySelective` 整行写回。问题有两个：

- **lost update**：两个线程同时读到 `locked=5`，各算各的，都写回 `locked=9`，一次锁定被覆盖；
- **NULL 触发 NPE**：`getStockLocked() + num` 遇到 null 直接抛异常。

把判断和累加合并为一条带条件的 UPDATE 后，这两个问题都不存在了。

---

## 3. 操作一：锁定库存 orderLockStock

### 3.1 流程

```
1. 入参判空（null / 空列表直接返回）
2. 建工作单头：order_sn / order_id / task_status="1"，拿到自增 taskId
3. for 每个购物项：
   3.1 跳过 null / skuId 空 / number 非正的项
   3.2 按 sku_id 查该 sku 的所有仓库（ware_sku 可能多行）
   3.3 for 每个仓库：
       lockStock(skuId, warehouseId, number) > 0 ?  →  写明细（task_id, sku_id, sku_nums, ware_id, lock_status=1），break
       否则试下一个仓库
   3.4 所有仓库都失败 → 抛 LockStockException
4. 方法结束；任一步抛异常，整个事务回滚
```

### 3.2 关键代码

```java
@Override
@Transactional(rollbackFor = Throwable.class)
public void orderLockStock(List<OrderItem> orderItemList) throws LockStockException {
    if (orderItemList == null || orderItemList.isEmpty()) {
        return;
    }

    // 1. 先建库存锁定工作单，供后续关单/超时解锁时使用
    OrderItem first = orderItemList.get(0);
    WareOrderTask task = new WareOrderTask();
    task.setOrderSn(first.getOrderSn());
    task.setOrderId(first.getOrderId());
    task.setTaskStatus("1"); // 1=已锁定，待解锁
    wareOrderTaskMapper.insertSelective(task);
    Long taskId = task.getId();

    // 2. 逐购物项锁定
    for (OrderItem item : orderItemList) {
        if (item == null || item.getSkuId() == null
                || item.getNumber() == null || item.getNumber() <= 0) {
            continue;
        }
        WareSkuExample example = new WareSkuExample();
        example.createCriteria().andSkuIdEqualTo(item.getSkuId());
        List<WareSku> wareSkuList = wareSkuCustomMapper.selectByExample(example);
        boolean locked = false;
        for (WareSku wareSku : wareSkuList) {
            if (wareSku == null || wareSku.getId() == null) {
                continue;
            }
            // 原子锁库存：影响行数 > 0 表示这个仓库锁定成功
            if (wareSkuCustomMapper.lockStock(
                    item.getSkuId(), wareSku.getWarehouseId(), item.getNumber()) > 0) {
                WareOrderTaskDetail detail = new WareOrderTaskDetail();
                detail.setTaskId(taskId);
                detail.setSkuId(item.getSkuId());
                detail.setSkuNums(item.getNumber());
                detail.setWareId(wareSku.getWarehouseId());
                detail.setLockStatus(1);
                wareOrderTaskDetailMapper.insertSelective(detail);
                locked = true;
                break; // 只锁第一个够货的仓库
            }
        }
        if (!locked) {
            throw new LockStockException("skuId:" + item.getSkuId() + "锁定失败");
        }
    }
}
```

### 3.3 要点说明

- **逐仓库尝试**：一个 sku 可能在多个仓库有库存。从第一个开始试，哪个够就锁哪个，锁定后 `break`，不为同一购物项锁多个仓库。
- **全部失败才算失败**：只有该 sku 的所有仓库都不够，才抛 `LockStockException`。Controller 捕获后转成 `code=500` 的 `ResponseData`。
- **工作单先建**：工作单头在锁库存之前写入。这样任一购物项失败抛异常时，已锁的库存和已写的头/明细会一起回滚——这正是 `@Transactional(rollbackFor = Throwable.class)` 的作用。`LockStockException` 是受检异常（继承 `Exception`），Spring 默认不回滚，必须显式声明 `Throwable.class`。
- **明细是解锁的依据**：`ware_id` 和 `sku_nums` 必须在此时写清楚，否则解锁时不知道该减哪个仓库、减多少。

---

## 4. 操作二：解锁库存 orderUnlockStock

### 4.1 流程

```
1. orderId 为 null → 直接返回
2. 按 order_id 查所有工作单头（一单可能多张，逐张处理）
3. for 每张工作单：
   3.1 按 task_id 查所有明细
   3.2 for 每条明细：
       - 跳过关键字段为 null 的脏明细
       - 幂等核心：原子 UPDATE 明细 lock_status 1→2
         （条件：id = 明细id AND lock_status = 1）
         影响行数 = 0 → 说明已被解锁，跳过
         影响行数 = 1 → 抢到本次解锁权，继续
       - releaseStock(skuId, wareId, skuNums)
         返回 0 → 抛 IllegalStateException，整个事务回滚
   3.3 全部处理完，更新工作单头 task_status="2"
```

### 4.2 关键代码

```java
@Override
@Transactional(rollbackFor = Throwable.class)
public void orderUnlockStock(Long orderId) {
    if (orderId == null) {
        return;
    }

    // 1. 按订单号找到库存锁定工作单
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

            // 3. 幂等核心：原子地把 lock_status 从 1 改成 2
            WareOrderTaskDetail toUpdate = new WareOrderTaskDetail();
            toUpdate.setLockStatus(2); // 2=已解锁
            WareOrderTaskDetailExample cond = new WareOrderTaskDetailExample();
            cond.createCriteria().andIdEqualTo(detail.getId()).andLockStatusEqualTo(1);
            int changed = wareOrderTaskDetailMapper.updateByExampleSelective(toUpdate, cond);
            if (changed == 0) {
                continue; // 状态已是 2，重复消息，跳过
            }

            // 4. 扣减已锁定数量；返回 0 说明数据异常，回滚
            int unlocked = wareSkuCustomMapper.releaseStock(
                    detail.getSkuId(), detail.getWareId(), detail.getSkuNums());
            if (unlocked == 0) {
                throw new IllegalStateException("解锁失败：skuId=" + detail.getSkuId()
                        + " 仓库=" + detail.getWareId() + " 已锁定数量不足");
            }
        }

        // 5. 整张工作单处理完，更新头状态
        WareOrderTask taskToUpdate = new WareOrderTask();
        taskToUpdate.setTaskStatus("2"); // 2=已解锁
        WareOrderTaskExample taskCond = new WareOrderTaskExample();
        taskCond.createCriteria().andIdEqualTo(task.getId());
        wareOrderTaskMapper.updateByExampleSelective(taskToUpdate, taskCond);
    }
}
```

### 4.3 幂等是怎么保证的

幂等的关键不是「先查状态再判断」，而是那条带条件的 UPDATE 本身：

```sql
UPDATE ware_order_task_detail SET lock_status = 2 WHERE id = ? AND lock_status = 1
```

- InnoDB 对同一行的 UPDATE 加排他锁，多个并发/重复请求必须串行执行；
- 第一个请求把 `lock_status` 从 1 改成 2，返回影响行数 1；
- 后续请求再执行时，`WHERE lock_status = 1` 已不匹配，返回 0，直接跳过；
- 只有影响行数为 1 的那次才去 `releaseStock`，所以库存只会被扣一次。

如果在 Java 里写「先 select 出状态，判断等于 1 再 update」，两个线程可能同时读到 1，然后都去解锁——这不是幂等。状态判断必须和状态修改合并为一条原子语句。

### 4.4 一致性保障

状态修改和库存扣减在同一个事务中：

- `releaseStock` 返回 0（库存数据异常）→ 抛 `IllegalStateException` → 整个事务回滚，`lock_status` 回到 1，库存不动；
- 不会出现「状态已是 2 但库存没减」或「库存减了但状态没变」的不一致。

如果未来解锁由 MQ 消息驱动，这个幂等设计可以直接承接消息重发：同一 `orderId` 的重复消息进来，状态闸门会拦住重复扣减。

---

## 5. 两个操作的对照

| 维度 | 锁定 `orderLockStock` | 解锁 `orderUnlockStock` |
| --- | --- | --- |
| HTTP 入口 | `POST /orderLockStock`，body 为购物项列表 | `POST /orderUnlockStock?orderId=`，query 参数 |
| 工作单头 | 新建，`task_status = "1"` | 按 `order_id` 查到后改 `task_status = "2"` |
| 工作单明细 | 每个购物项写一条，`lock_status = 1`，记 `ware_id` + `sku_nums` | 按 `task_id` 取出，用 `lock_status 1→2` 做闸门 |
| 库存表 | `stock_locked = stock_locked + num` | `stock_locked = stock_locked - num` |
| 原子 UPDATE 的守卫 | `stock - stock_locked >= num`（防超卖） | `IFNULL(stock_locked,0) >= num`（防减成负数） |
| 幂等 | 不需要（下单调用一次） | 需要，靠明细状态条件更新 |
| 失败处理 | 抛 `LockStockException`，Controller 转 500 | 抛 `IllegalStateException`，事务回滚 |
| 事务注解 | `@Transactional(rollbackFor = Throwable.class)` | 同左 |
| 失败粒度 | 任一购物项失败，整单回滚 | 任一条明细异常，整张工作单回滚 |

---

## 6. 状态字段约定

当前实现用到的取值（与 shop-a 的历史数据惯例一致）：

| 字段 | 取值 | 含义 |
| --- | --- | --- |
| `ware_order_task.task_status` | `1` | 已锁定，待解锁（锁定方法写入） |
| | `2` | 已解锁（解锁方法写入） |
| `ware_order_task_detail.lock_status` | `1` | 已锁定（锁定方法写入） |
| | `2` | 已解锁（解锁方法写入） |

数据库中还存在 `task_status` = 3/4、`lock_status` = 0 的历史数据，说明原项目还定义了别的阶段（常见约定：`lock_status = 3` 表示库存已真实扣减、订单确认后）。当前这两个方法只使用 1 和 2。若要接「支付成功后扣减真实库存」，可以沿用 `lock_status = 3` 扩展第三个操作，并保持同样的「状态闸门 + 原子 SQL + 事务」模式。

---

## 7. 实测验证记录

环境：JDK 8 + 本地 MySQL 8，provider 以 `--server.port=19001 --eureka.client.enabled=false` 启动，数据源 URL 追加 `allowPublicKeyRetrieval=true`。

| 场景 | 操作 | 结果 |
| --- | --- | --- |
| 成功锁定 | orderId=9100，skuId=1 锁 7 件 | `stock_locked` 5→12；工作单 `task_status=1`；明细 `lock_status=1` |
| 成功解锁 | `orderUnlockStock?orderId=9100` | `stock_locked` 12→5；明细 `lock_status=2`；头 `task_status=2` |
| 重复解锁 | 再次调用同一 orderId | `stock_locked` 保持 5，未变负，幂等生效 |
| 并发解锁 | 先锁 9 件（locked=14），3 个请求同时解锁 | 只有一个真正扣减，最终 `locked=5`（不是 14-27），无异常日志 |
| 事务回滚（锁定侧） | 两个购物项，第二项 sku 不存在 | 第一项已锁的件数与工作单全部回滚 |
| 并发防超卖（锁定侧） | skuId=6 可用 25，两个请求各锁 20 | 只有一个成功，最终 `locked=20` 而非 40 |

测试数据（工作单、明细）已删除，`ware_sku.stock_locked` 已恢复原值。

---

## 8. 已知限制与后续项

1. **工作单头信息只取第一个购物项**：`order_sn`、`order_id` 来自 `orderItemList.get(0)`，要求同一次调用的所有购物项属于同一订单。调用方需保证这一点。
2. **一单多工作单**：解锁按 `order_id` 查出所有工作单逐张处理，兼容同一订单多次锁定的情况；但锁定侧每次调用都会新建一张工作单，是否合并由调用方决定。
3. **不删除旧数据**：解锁只改状态，不删除工作单和明细，保留完整审计轨迹。若数据量增长需要归档，另行处理。
4. **库存为 NULL 的历史数据**：`lockStock` 的守卫条件 `stock - stock_locked >= num` 未加 IFNULL；若 `stock` 或 `stock_locked` 为 NULL，条件不成立，该仓库会被跳过（不会误锁，属于安全行为）。`releaseStock` 已加 IFNULL。
5. **真实扣减库存未实现**：当前只有「锁定/解锁」，支付成功后把 `stock` 真正减少、`stock_locked` 相应减少的步骤尚未实现，可按第 6 节的 `lock_status=3` 约定扩展。
6. **改动尚未提交**：本次库存相关改动（两条 SQL、两个方法、Controller 入口、接口声明）都在工作区，尚未 git commit。
