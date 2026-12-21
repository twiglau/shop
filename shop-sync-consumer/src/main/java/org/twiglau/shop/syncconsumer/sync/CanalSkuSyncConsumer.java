package org.twiglau.shop.syncconsumer.sync;

import com.alibaba.otter.canal.client.CanalConnector;
import com.alibaba.otter.canal.client.CanalConnectors;
import com.alibaba.otter.canal.protocol.CanalEntry;
import com.alibaba.otter.canal.protocol.Message;
import com.alibaba.otter.canal.protocol.exception.CanalClientException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.EventListener;
import org.springframework.data.elasticsearch.core.ElasticsearchRestTemplate;
import org.springframework.data.elasticsearch.core.IndexOperations;
import org.springframework.data.elasticsearch.core.query.IndexQuery;
import org.springframework.data.elasticsearch.core.query.IndexQueryBuilder;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.twiglau.shop.common.pojo.SearchSkuInfo;

import javax.annotation.PreDestroy;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Component
public class CanalSkuSyncConsumer {

    @Value("${canal.host:127.0.0.1}")
    private String canalHost;

    @Value("${canal.port:11111}")
    private int canalPort;

    @Value("${canal.destination:shop}")
    private String destination;

    @Value("${canal.poll-batch-size:100}")
    private int pollBatchSize;

    @Value("${canal.poll-interval-ms:1000}")
    private long pollIntervalMs;

    private final ElasticsearchRestTemplate elasticsearchRestTemplate;

    /**
     * @Lazy 自注入：让 self.pollLoopAsync() 走 Spring AOP 代理
     * Spring @Async 基于代理，同类内部 this.pollLoopAsync() 会绕过代理 → @Async 不生效
     */
    @Lazy @Autowired
    private CanalSkuSyncConsumer self;

    private CanalConnector connector;
    private volatile boolean running = true;

    public CanalSkuSyncConsumer(ElasticsearchRestTemplate elasticsearchRestTemplate) {
        this.elasticsearchRestTemplate = elasticsearchRestTemplate;
    }

    /**
     * ⭐ ApplicationReadyEvent 触发（应用完全启动后）再启动 Canal 消费循环。
     * 不用 @PostConstruct 的原因：@PostConstruct 执行时 self 代理 bean 还在创建中，
     * 调 self.pollLoopAsync() 会触发 BeanCurrentlyInCreationException。
     * ApplicationReadyEvent 在所有 bean 创建完后才触发，self 代理已完全就绪。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        ensureIndex();

        int maxAttempts = 10;
        int intervalMs = 3000;
        CanalClientException lastEx = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                this.connector = CanalConnectors.newSingleConnector(
                        new InetSocketAddress(canalHost, canalPort),
                        destination, "", "");
                connector.connect();
                // 不传 filter！直接 subscribe() 用 Canal Server instance.properties 里的默认 filter.regex
                // 这样不会触发 filter change → EventParser 不会重置 → binlog dump 不会断
                connector.subscribe();

                log.info("Canal 连接成功，destination={}, pollBatchSize={}", destination, pollBatchSize);

                self.pollLoopAsync();
                return;
            } catch (CanalClientException e) {
                lastEx = e;
                log.warn("Canal 连接失败（第 {}/{} 次）：{}，{}ms 后重试...",
                        attempt, maxAttempts, e.getMessage(), intervalMs);
                cleanupConnector();
                sleepQuietly(intervalMs);
            } catch (Exception e) {
                cleanupConnector();
                log.error("Canal 初始化未知异常", e);
                return;
            }
        }

        log.error("Canal 连接失败（已重试 {} 次），sync-consumer 将不消费 binlog。" +
                  "启动 Canal Server 后重启 sync-consumer 即可恢复。", maxAttempts, lastEx);
    }

    /**
     * 确保 ES 索引存在，并按 SearchSkuInfo 的 @Field 注解创建映射。
     * 否则首次 bulkIndex 会由 ES 动态映射创建索引，IK 分词器等配置不会生效。
     */
    private void ensureIndex() {
        try {
            IndexOperations indexOps = elasticsearchRestTemplate.indexOps(SearchSkuInfo.class);
            if (!indexOps.exists()) {
                indexOps.createWithMapping();
                log.info("ES 索引 {} 创建成功（含 @Field 映射）", indexOps.getIndexCoordinates().getIndexName());
            }
        } catch (Exception e) {
            log.error("ES 索引初始化失败", e);
        }
    }

    private void cleanupConnector() {
        if (connector != null) {
            try { connector.disconnect(); } catch (Exception ignored) {}
            connector = null;
        }
    }

    private void sleepQuietly(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }

    @Async("canalExecutor")
    public void pollLoopAsync() {
        log.info("Canal @Async pollLoop 开始，线程={}", Thread.currentThread().getName());
        pollLoop();
    }

    @PreDestroy
    public void stop() {
        this.running = false;
        if (connector != null) {
            connector.disconnect();
            log.info("Canal 连接已断开");
        }
    }

    private void pollLoop() {
        int pollCount = 0;
        while (running) {
            try {
                Message message = connector.getWithoutAck(pollBatchSize);
                long batchId = message.getId();
                int size = message.getEntries().size();
                pollCount++;

                // 每 10 次 poll 或者有数据时打日志
                if (size > 0 || pollCount % 10 == 0) {
                    log.info("Canal poll #{} batchId={}, entries={}", pollCount, batchId, size);
                }

                if (size == 0) {
                    Thread.sleep(pollIntervalMs);
                    continue;
                }

                List<CanalEntry.RowData> upsertBucket = new ArrayList<>();
                List<CanalEntry.RowData> deleteBucket = new ArrayList<>();

                for (CanalEntry.Entry entry : message.getEntries()) {
                    log.info("  → Canal Entry type={}, table={}",
                            entry.getEntryType(),
                            entry.getHeader() != null ? entry.getHeader().getTableName() : "null");
                    switch (entry.getEntryType()) {
                        case TRANSACTIONBEGIN:
                        case TRANSACTIONEND:
                            continue;
                        case ROWDATA:
                            dispatch(entry, upsertBucket, deleteBucket);
                            break;
                        default:
                            continue;
                    }
                }

                log.info("  → upsertBucket={}, deleteBucket={}", upsertBucket.size(), deleteBucket.size());

                boolean allOK = true;
                if (!upsertBucket.isEmpty()) allOK &= handleUpsert(upsertBucket);
                if (!deleteBucket.isEmpty())   allOK &= handleDelete(deleteBucket);

                if (allOK) {
                    connector.ack(batchId);
                    log.debug("Canal ack batchId={}, upsert={}, delete={}",
                            batchId, upsertBucket.size(), deleteBucket.size());
                } else {
                    connector.rollback(batchId);
                    log.warn("Canal rollback batchId={}", batchId);
                    Thread.sleep(5000);
                }

            } catch (Exception e) {
                log.error("Canal poll 循环异常", e);
                try { Thread.sleep(5000); } catch (InterruptedException ignored) {}
            }
        }
    }

    private void dispatch(CanalEntry.Entry entry,
                          List<CanalEntry.RowData> upsertBucket,
                          List<CanalEntry.RowData> deleteBucket) {
        CanalEntry.RowChange change;
        try {
            change = CanalEntry.RowChange.parseFrom(entry.getStoreValue());
        } catch (Exception e) {
            log.error("解析 RowChange 失败", e);
            return;
        }

        CanalEntry.EventType eventType = change.getEventType();
        String tableName = entry.getHeader().getTableName();

        if (!isSkuRelatedTable(tableName)) return;

        switch (eventType) {
            case INSERT:
            case UPDATE:
                upsertBucket.addAll(change.getRowDatasList());
                break;
            case DELETE:
                deleteBucket.addAll(change.getRowDatasList());
                break;
            default:
                log.debug("忽略 EventType={}, table={}", eventType, tableName);
                break;
        }
    }

    private boolean isSkuRelatedTable(String tableName) {
        switch (tableName) {
            case "sku_info":
            case "sku_sale_attr_value":
            case "sku_image":
                return true;
            default:
                return false;
        }
    }

    private boolean handleUpsert(List<CanalEntry.RowData> rows) {
        try {
            List<IndexQuery> queries = new ArrayList<>(rows.size());
            for (CanalEntry.RowData rowData : rows) {
                List<CanalEntry.Column> after = rowData.getAfterColumnsList();
                SearchSkuInfo esDoc = convertColumnsToSearchSkuInfo(after);
                if (esDoc == null) continue;

                IndexQuery query = new IndexQueryBuilder()
                        .withId(String.valueOf(esDoc.getId()))
                        .withObject(esDoc)
                        .build();
                queries.add(query);
            }

            if (!queries.isEmpty()) {
                elasticsearchRestTemplate.bulkIndex(queries, SearchSkuInfo.class);
                log.info("ES bulk upsert {} 条", queries.size());
            }
            return true;
        } catch (Exception e) {
            log.error("ES upsert 失败", e);
            return false;
        }
    }

    private boolean handleDelete(List<CanalEntry.RowData> rows) {
        try {
            List<Long> ids = new ArrayList<>(rows.size());
            for (CanalEntry.RowData rowData : rows) {
                // DELETE event 只有 beforeColumnsList
                List<CanalEntry.Column> before = rowData.getBeforeColumnsList();
                Long id = findIdColumn(before);
                if (id != null) ids.add(id);
            }

            if (ids.isEmpty()) return true;
            for (Long id : ids) {
                elasticsearchRestTemplate.delete(String.valueOf(id), SearchSkuInfo.class);
            }
            log.info("ES delete {} 条，ids={}", ids.size(), ids);
            return true;
        } catch (Exception e) {
            log.error("ES delete 失败", e);
            return false;
        }
    }

    private SearchSkuInfo convertColumnsToSearchSkuInfo(List<CanalEntry.Column> columns) {
        if (columns == null || columns.isEmpty()) return null;
        SearchSkuInfo doc = new SearchSkuInfo();
        for (CanalEntry.Column col : columns) {
            String name = col.getName();
            String val  = col.getValue();
            if (val == null || val.isEmpty()) continue;
            switch (name) {
                case "id":             doc.setId(Long.parseLong(val)); break;
                case "price":          doc.setPrice(Double.parseDouble(val)); break;
                case "sku_name":       doc.setSkuName(val); break;
                case "sku_desc":       doc.setSkuDesc(val); break;
                case "catalog3_id":    doc.setCatalog3Id(Long.parseLong(val)); break;
                case "sku_default_img": doc.setSkuDefaultImg(val); break;
                default: break;
            }
        }
        return doc.getId() != null ? doc : null;
    }

    private Long findIdColumn(List<CanalEntry.Column> columns) {
        for (CanalEntry.Column col : columns) {
            if ("id".equals(col.getName()) || "sku_id".equals(col.getName())) {
                try { return Long.parseLong(col.getValue()); }
                catch (NumberFormatException e) { return null; }
            }
        }
        return null;
    }
}
