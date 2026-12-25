#!/usr/bin/env bash
# 导入商品 SKU 数据到 Elasticsearch 的 shop 索引，供 /shop/list 页面查询。
#
# 使用前提：
#   1. 已启动 deploy/infra/docker-compose.yml 中的 elasticsearch（含 analysis-ik 插件）
#   2. shop 索引已按 SearchSkuInfo 的 @Field 注解创建映射
#      （启动 shop-sync-consumer 会自动 ensureIndex()，或先手动执行：
#       curl -X PUT "http://127.0.0.1:9200/shop" -H 'Content-Type: application/json' -d '{
#         "mappings":{"properties":{
#           "price":{"type":"double"},
#           "skuName":{"type":"text","analyzer":"ik_max_word","search_analyzer":"ik_smart"},
#           "skuDesc":{"type":"text","analyzer":"ik_max_word","search_analyzer":"ik_smart"},
#           "catalog3Id":{"type":"long"},
#           "skuDefaultImg":{"type":"keyword"},
#           "skuAttrValueList":{"type":"object"}
#         }}
#       }'）
#
# 用法：
#   ./deploy/es/import.sh                    # 默认 http://127.0.0.1:9200
#   ./deploy/es/import.sh http://host:9200   # 指定 ES 地址
#
# 说明：若 Canal + shop-sync-consumer 正常运行，MySQL 中 sku_info 的变更会自动增量同步；
#       本脚本用于初始化环境或一次性补齐历史数据，重复执行是幂等的（按 _id 覆盖）。

set -euo pipefail

ES="${1:-http://127.0.0.1:9200}"
NDJSON="$(cd "$(dirname "$0")" && pwd)/shop-bulk-init.ndjson"

echo "导入商品 ES 文档：${NDJSON} -> ${ES}/shop"
RESULT="$(curl -sS -H 'Content-Type: application/x-ndjson' \
  -X POST "${ES}/_bulk?refresh=true" --data-binary "@${NDJSON}")"

echo "${RESULT}" | python3 -c '
import sys, json
d = json.load(sys.stdin)
items = d.get("items", [])
ok = sum(1 for i in items if i.get("index", {}).get("status") in (200, 201))
failed = [i for i in items if i.get("index", {}).get("status") not in (200, 201)]
print("成功: %d 条, 失败: %d 条, errors=%s" % (ok, len(failed), d.get("errors")))
if failed:
    print("失败详情:", json.dumps(failed[:3], ensure_ascii=False))
    sys.exit(1)
'

echo "验证：curl -s '${ES}/shop/_count'"
echo "按分类查询：curl -s '${ES}/shop/_search?q=catalog3Id:86'"
