# ElasticSearch
Lucene是apache软件基金会 4jakarta 项目组的一个子项目，是一个开放源代码的全文检索引擎工具包，但不是一个完成的全文检索引擎，
而是一个全文检索引擎的架构，提供了完整的查询引擎和索引引擎，不分文本分析引擎；

ElasticSearch是一个基于Lucene的搜索服务器。它提供了一个「分布式」多用户能力的全文搜索引擎，基于RESTful web接口。

Elasticsearch是用Java语言开发的，并作为Apache许可条款下的开放源码发布，是一种流行的企业级搜索引擎。Elasticsearch用于云计算中，
能够达到实时搜索，稳定，可靠，快速，安装使用方便。官方客户端在Java,.NET(C#),PHP,Python,Apache Groovy,Ruby和许多其他语言中都是
可用的。根据DB-Engines的排名显示，Elasticsearch是最受欢迎的企业搜索引擎，其次是Apache Solr,也是基于Lucene的；


## Document(文档)

- document是es可以被搜索的最小单元，可以将其类比为 mysql 中某张表的一条数据；
- document包含多个(Field)字段，每个字段都有类型(字符串，数值，布尔，日期等);
- document数据以json格式存储在ES中;
- 每个document对应一个唯一id,可以自定指定或者由ES自动生成;

## 元数据

```json
{
  "_index": ".kibana_1",
  "_type": "_doc",
  "_id": "telemetry:telemetry",
  "_version": 5,
  "_seq_no": 62,
  "_primary_term": 1,
  "found": true,
  "_source": {
    "telemetry": {
      "userHasSeenNotice": true,
      "reportFailureCount": 0,
      "lastReported": 1598345267277
    },
    "type": "telemetry",
    "references": [],
    "updated_at": "2020-08-25T08:47:47.277Z"
  }
}
```

重点字段：

| 字段 | 含义 |
|-----|------|
|_index | 数据所属索引 |
|_id | 文档唯一 ID |
|_version | 文档版本号 |
|_seq_no | 文档操作序列号 |
|_primary_term | 主分片任期编号 |
|found | 是否查询到文档 |
|_source | 文档实际存储的数据 |

其中最重要的是 _source, 这是需关注的业务数据内容；

## Index(索引)

Index,索引，是文档(Document)的容器，是一类文档的集合；
ElasticSearch将它的数据存储在一个或多个索引(index)中。索引就像数据库，可以向索引写入文档或者从索引中读取文档。

索引这个词在ElasticSearch会有两种意思:
- 索引(名词)
  > 类比传统的关系型数据库领域来说，**索引相当于SQL中的一个数据库(Database)**. 索引由其名称（必须为全小写字符）进行表示；
- 索引(动词)
  > 保存一个文档到索引的过程；这非常类似于SQL语句中的INSERT关键词。如果该文档已存在时，那就相当于数据库的UPDATE;

索引名必须小写，不能以下划线开头，不能包含逗号；

## Type(类型)

在一个索引中，可以定义一种或多种类型。 一个类型是你的索引的一个逻辑上的分类/分区，其语义完全由你决定。通常，会为具有一组共同
字段的文档定义一个类型。
比如说，假设运营一个电商平台并且将你所有的数据存储到一个索引中。在这个索引中，你可以为 1),用户数据定义一个类型，2),为订单数据定义另
一个类型，3)也可以为商品数据定义另一个类型；

从ES 6.0开始，Type已经过时，7.0开始，**一个索引只能创建一个type:"_doc"**


## Mapping(映射)

mapping是处理数据的方式和规则方面做一些限制，如某个字段的数据类型，默认值，分析器，是否被索引等等，这些都是映射里面可以
设置的。另外还有处理ES里面数据的一些使用规则设置也叫做 映射。类比字段约束；

## 类比

| MySQL | ElasticSearch                                     |
|-------|---------------------------------------------------|
|Datebase | Index                                             |
|Table | Type（_doc）                                        |
|Row | Document                                          |
|Column | Field                                             |
|Schema(约束/模式) | Mapping                                           |
|SQL | Query DSL(Query Domain Specific Language)查询领域特定语句 |






















