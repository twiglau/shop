-- MySQL dump 10.13  Distrib 8.4.9, for macos26.4 (arm64)
--
-- Host: localhost    Database: shop
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Current Database: `shop`
--

CREATE DATABASE /*!32312 IF NOT EXISTS*/ `shop` /*!40100 DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci */ ;

USE `shop`;

--
-- Table structure for table `base_attr_info`
--

DROP TABLE IF EXISTS `base_attr_info`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `base_attr_info` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `attr_name` varchar(100) DEFAULT NULL COMMENT '属性名称',
  `catalog3_id` bigint DEFAULT NULL,
  `is_enabled` varchar(100) DEFAULT '1' COMMENT '启用：1 停用：0',
  PRIMARY KEY (`id`),
  KEY `idx_catalog3_id` (`catalog3_id`)
) ENGINE=InnoDB AUTO_INCREMENT=12 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='BaseAttrInfo';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `base_attr_info`
--

LOCK TABLES `base_attr_info` WRITE;
/*!40000 ALTER TABLE `base_attr_info` DISABLE KEYS */;
INSERT INTO `base_attr_info` VALUES (1,'屏幕尺寸',1,'1'),(2,'分辨率',1,'1'),(3,'机身颜色',6,'1'),(4,'运行内存',6,'1'),(5,'存储容量',6,'1'),(6,'能效等级',3,'1'),(7,'总容量',3,'1'),(8,'CPU型号',7,'1'),(10,'TMP_测试属性_改',6,'0');
/*!40000 ALTER TABLE `base_attr_info` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `base_attr_value`
--

DROP TABLE IF EXISTS `base_attr_value`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `base_attr_value` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `value_name` varchar(100) DEFAULT NULL COMMENT '属性值名称',
  `attr_id` bigint DEFAULT NULL COMMENT '属性id',
  `is_enabled` varchar(100) DEFAULT '1' COMMENT '启用：1 停用：0 1',
  PRIMARY KEY (`id`),
  KEY `idx_attr_id` (`attr_id`)
) ENGINE=InnoDB AUTO_INCREMENT=26 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='BaseAttrValue';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `base_attr_value`
--

LOCK TABLES `base_attr_value` WRITE;
/*!40000 ALTER TABLE `base_attr_value` DISABLE KEYS */;
INSERT INTO `base_attr_value` VALUES (1,'55英寸',1,'1'),(2,'65英寸',1,'1'),(3,'75英寸',1,'1'),(4,'4K',2,'1'),(5,'8K',2,'1'),(6,'星空黑',3,'1'),(7,'极光蓝',3,'1'),(8,'月光银',3,'1'),(9,'8GB',4,'1'),(10,'12GB',4,'1'),(11,'16GB',4,'1'),(12,'256GB',5,'1'),(13,'512GB',5,'1'),(14,'一级能效',6,'1'),(15,'二级能效',6,'1'),(16,'500L',7,'1'),(17,'600L',7,'1'),(18,'i7-12700H',8,'1'),(19,'i9-12900H',8,'1'),(22,'TMP_新值',10,'1');
/*!40000 ALTER TABLE `base_attr_value` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `base_catalog1`
--

DROP TABLE IF EXISTS `base_catalog1`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `base_catalog1` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '编号',
  `name` varchar(200) DEFAULT NULL COMMENT '分类名称',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='BaseCatalog1';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `base_catalog1`
--

LOCK TABLES `base_catalog1` WRITE;
/*!40000 ALTER TABLE `base_catalog1` DISABLE KEYS */;
INSERT INTO `base_catalog1` VALUES (1,'家用电器'),(2,'手机数码'),(3,'服装鞋帽'),(4,'家居日用'),(5,'美妆个护'),(6,'食品生鲜');
/*!40000 ALTER TABLE `base_catalog1` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `base_catalog2`
--

DROP TABLE IF EXISTS `base_catalog2`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `base_catalog2` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '编号',
  `name` varchar(200) DEFAULT NULL COMMENT '二级分类名称',
  `catalog1_id` int DEFAULT NULL COMMENT '一级分类编号',
  PRIMARY KEY (`id`),
  KEY `idx_catalog1_id` (`catalog1_id`)
) ENGINE=InnoDB AUTO_INCREMENT=13 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='BaseCatalog2';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `base_catalog2`
--

LOCK TABLES `base_catalog2` WRITE;
/*!40000 ALTER TABLE `base_catalog2` DISABLE KEYS */;
INSERT INTO `base_catalog2` VALUES (1,'电视',1),(2,'冰洗空调',1),(3,'手机',2),(4,'电脑',2),(5,'相机',2),(6,'男装',3),(7,'女装',3),(8,'厨具',4),(9,'收纳用品',4),(10,'护肤',5),(11,'休闲零食',6),(12,'咖啡茶饮',6);
/*!40000 ALTER TABLE `base_catalog2` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `base_catalog3`
--

DROP TABLE IF EXISTS `base_catalog3`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `base_catalog3` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `name` varchar(200) DEFAULT NULL COMMENT '三级分类名称',
  `catalog2_id` bigint DEFAULT NULL COMMENT '二级分类编号',
  PRIMARY KEY (`id`),
  KEY `idx_catalog2_id` (`catalog2_id`)
) ENGINE=InnoDB AUTO_INCREMENT=19 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='BaseCatalog3';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `base_catalog3`
--

LOCK TABLES `base_catalog3` WRITE;
/*!40000 ALTER TABLE `base_catalog3` DISABLE KEYS */;
INSERT INTO `base_catalog3` VALUES (1,'平板电视',1),(2,'曲面电视',1),(3,'对开门冰箱',2),(4,'壁挂空调',2),(5,'滚筒洗衣机',2),(6,'智能手机',3),(7,'游戏本',4),(8,'轻薄本',4),(9,'微单相机',5),(10,'休闲夹克',6),(11,'连衣裙',7),(12,'炒锅',8),(13,'收纳盒',9),(14,'面膜',10),(15,'精华液',10),(16,'坚果炒货',11),(17,'咖啡豆',12),(18,'茶叶',12);
/*!40000 ALTER TABLE `base_catalog3` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `base_sale_attr`
--

DROP TABLE IF EXISTS `base_sale_attr`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `base_sale_attr` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `name` varchar(200) DEFAULT NULL COMMENT '销售属性名称',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='BaseSaleAttr';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `base_sale_attr`
--

LOCK TABLES `base_sale_attr` WRITE;
/*!40000 ALTER TABLE `base_sale_attr` DISABLE KEYS */;
INSERT INTO `base_sale_attr` VALUES (1,'颜色'),(2,'版本'),(3,'尺寸'),(4,'容量'),(5,'内存');
/*!40000 ALTER TABLE `base_sale_attr` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `brand`
--

DROP TABLE IF EXISTS `brand`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `brand` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(200) DEFAULT NULL,
  `first_letter` varchar(200) DEFAULT NULL COMMENT '首字母',
  `sort` int DEFAULT NULL,
  `factory_status` int DEFAULT NULL COMMENT '是否为品牌制造商：0->不是；1->是',
  `show_status` int DEFAULT NULL,
  `product_count` int DEFAULT NULL COMMENT '产品数量',
  `product_comment_count` int DEFAULT NULL COMMENT '产品评论数量',
  `logo` varchar(200) DEFAULT NULL COMMENT '品牌logo',
  `big_pic` varchar(200) DEFAULT NULL COMMENT '专区大图',
  `brand_story` text COMMENT '品牌故事',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Brand';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `brand`
--

LOCK TABLES `brand` WRITE;
/*!40000 ALTER TABLE `brand` DISABLE KEYS */;
INSERT INTO `brand` VALUES (1,'小米','X',1,1,1,3,256,'/logo/xiaomi.png','/bigpic/xiaomi.jpg','专注于智能硬件和电子产品研发'),(2,'华为','H',2,1,1,3,312,'/logo/huawei.png','/bigpic/huawei.jpg','构建全场景智慧生活体验'),(3,'海尔','H',3,1,1,2,180,'/logo/haier.png','/bigpic/haier.jpg','全球领先的家用电器品牌'),(4,'联想','L',4,1,1,2,145,'/logo/lenovo.png','/bigpic/lenovo.jpg','智能设备与解决方案提供商'),(5,'美的','M',5,1,1,1,98,'/logo/midea.png','/bigpic/midea.jpg','智慧家居生活引领者'),(6,'OPPO','O',6,1,1,1,205,'/logo/oppo.png','/bigpic/oppo.jpg','至美科技，影像旗舰'),(7,'海信','H',7,1,1,1,76,'/logo/hisense.png','/bigpic/hisense.jpg','显示技术与家电制造'),(8,'格力','G',8,1,1,1,88,'/logo/gree.png','/bigpic/gree.jpg','掌握核心科技');
/*!40000 ALTER TABLE `brand` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `cart_item`
--

DROP TABLE IF EXISTS `cart_item`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `cart_item` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `product_id` bigint DEFAULT NULL,
  `product_sku_id` bigint DEFAULT NULL,
  `member_id` bigint DEFAULT NULL,
  `quantity` int DEFAULT NULL COMMENT '购买数量',
  `price` decimal(10,2) DEFAULT NULL COMMENT '添加到购物车的价格',
  `sp1` varchar(100) DEFAULT NULL COMMENT '销售属性1',
  `sp2` varchar(100) DEFAULT NULL COMMENT '销售属性2',
  `sp3` varchar(100) DEFAULT NULL COMMENT '销售属性3',
  `product_pic` varchar(200) DEFAULT NULL COMMENT '商品主图',
  `product_name` varchar(200) DEFAULT NULL COMMENT '商品名称',
  `product_sub_title` varchar(200) DEFAULT NULL COMMENT '商品副标题（卖点）',
  `product_sku_code` varchar(200) DEFAULT NULL COMMENT '商品sku条码',
  `member_nickname` varchar(100) DEFAULT NULL COMMENT '会员昵称',
  `create_date` datetime DEFAULT NULL COMMENT '创建时间',
  `modify_date` datetime DEFAULT NULL COMMENT '修改时间',
  `delete_status` int DEFAULT NULL COMMENT '是否删除',
  `product_category_id` bigint DEFAULT NULL COMMENT '商品分类',
  `product_brand` varchar(100) DEFAULT NULL,
  `product_sn` varchar(100) DEFAULT NULL,
  `product_attr` text COMMENT '商品销售属性:[{"key":"颜色","value":"颜色"},{"key":"容量","value":"4G"}]',
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`),
  KEY `idx_product_sku_id` (`product_sku_id`),
  KEY `idx_member_id` (`member_id`),
  KEY `idx_product_category_id` (`product_category_id`)
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='CartItem';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `cart_item`
--

LOCK TABLES `cart_item` WRITE;
/*!40000 ALTER TABLE `cart_item` DISABLE KEYS */;
INSERT INTO `cart_item` VALUES (1,1,2,1,1,2899.00,'黑色','65英寸','','/images/sku/2.jpg','小米电视5','4K超高清','SKU002','张三','2026-12-07 10:00:00','2026-12-07 10:00:00',0,1,'小米','P001','[{\"key\":\"颜色\",\"value\":\"黑色\"}]'),(2,2,3,1,2,5999.00,'雅丹黑','256GB','','/images/sku/3.jpg','华为Mate60','卫星通信','SKU003','张三','2026-12-07 11:20:00','2026-12-07 11:20:00',0,6,'华为','P002','[{\"key\":\"颜色\",\"value\":\"雅丹黑\"}]'),(3,6,11,2,1,4499.00,'星空黑','标准版','','/images/sku/11.jpg','OPPO Find X6','哈苏影像','SKU011','李四','2026-12-06 15:30:00','2026-12-06 15:30:00',0,6,'OPPO','P006','[{\"key\":\"颜色\",\"value\":\"星空黑\"}]'),(4,9,17,3,1,6299.00,'深空灰','i5','','/images/sku/17.jpg','华为MateBook 14','2K触控屏','SKU017','王五','2026-12-05 09:10:00','2026-12-05 09:10:00',0,8,'华为','P009','[{\"key\":\"内存\",\"value\":\"16GB\"}]'),(5,4,7,4,1,8999.00,'黑色','RTX4060','','/images/sku/7.jpg','拯救者Y9000P','高性能游戏本','SKU007','赵六','2026-12-04 20:15:00','2026-12-04 20:15:00',0,7,'联想','P004','[{\"key\":\"内存\",\"value\":\"16GB\"}]'),(6,5,9,5,1,3299.00,'白色','10kg','','/images/sku/9.jpg','美的滚筒洗衣机','洗烘一体','SKU009','孙七','2026-12-03 14:45:00','2026-12-03 14:45:00',0,5,'美的','P005','[{\"key\":\"容量\",\"value\":\"10kg\"}]'),(7,8,15,8,2,2899.00,'白色','1.5匹','','/images/sku/15.jpg','格力壁挂空调','变频冷暖','SKU015','郑十','2026-12-02 08:30:00','2026-12-02 08:30:00',0,4,'格力','P008','[{\"key\":\"尺寸\",\"value\":\"1.5匹\"}]'),(8,10,19,9,1,3999.00,'黑色','75英寸','','/images/sku/19.jpg','小米电视','4K大屏','SKU019','郑十二','2026-12-08 12:00:00','2026-12-08 12:00:00',0,1,'小米','P010','[{\"key\":\"尺寸\",\"value\":\"75英寸\"}]');
/*!40000 ALTER TABLE `cart_item` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `comment`
--

DROP TABLE IF EXISTS `comment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `comment` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `product_id` bigint DEFAULT NULL,
  `member_nick_name` varchar(200) DEFAULT NULL,
  `product_name` varchar(200) DEFAULT NULL,
  `star` int DEFAULT NULL COMMENT '评价星数：0->5',
  `member_ip` varchar(100) DEFAULT NULL COMMENT '评价的ip',
  `create_time` datetime DEFAULT NULL,
  `show_status` int DEFAULT NULL,
  `product_attribute` text COMMENT '购买时的商品属性',
  `collect_couont` int DEFAULT NULL,
  `read_count` int DEFAULT NULL,
  `content` text,
  `pics` text COMMENT '上传图片地址，以逗号隔开',
  `member_icon` varchar(100) DEFAULT NULL COMMENT '评论用户头像',
  `replay_count` int DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`)
) ENGINE=InnoDB AUTO_INCREMENT=11 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Comment';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `comment`
--

LOCK TABLES `comment` WRITE;
/*!40000 ALTER TABLE `comment` DISABLE KEYS */;
INSERT INTO `comment` VALUES (1,1,'张三','小米电视 5',5,'192.168.1.10','2026-12-09 10:00:00',1,'黑色 55英寸',2,15,'画面清晰，物流很快，非常满意！','/comment/1-1.jpg,/comment/1-2.jpg','/icon/1.png',1),(2,2,'李四','华为 Mate 60',5,'192.168.1.11','2026-12-11 10:00:00',1,'雅丹黑 256GB',5,32,'信号稳定，卫星通信很实用','/comment/2-1.jpg','/icon/2.png',1),(3,5,'孙七','美的滚筒洗衣机',4,'192.168.1.12','2026-12-09 15:00:00',1,'白色 10kg',1,8,'洗得很干净，噪音略大','','/icon/5.png',0),(4,10,'周八','小米 75英寸电视',5,'192.168.1.13','2026-12-12 09:00:00',1,'黑色 75英寸',3,45,'大屏震撼，性价比高','/comment/4-1.jpg','/icon/6.png',1),(5,8,'周八','格力壁挂空调',4,'192.168.1.13','2026-12-12 09:30:00',1,'白色 1.5匹',0,12,'制冷快，安装师傅很专业','','/icon/6.png',1),(6,4,'李十三','联想拯救者 Y9000P',5,'192.168.1.14','2026-12-08 16:00:00',1,'黑色 i9',8,60,'性能强劲，散热给力','/comment/6-1.jpg,/comment/6-2.jpg','/icon/10.png',1),(7,4,'王五','联想拯救者 Y9000P',4,'192.168.1.15','2026-12-10 11:00:00',1,'黑色 RTX4060',1,20,'游戏流畅，屏幕素质好','','/icon/3.png',1),(8,3,'李四','海尔对开门冰箱',5,'192.168.1.11','2026-12-13 14:00:00',1,'银灰 500L',2,18,'容量大，保鲜效果好','/comment/8-1.jpg','/icon/2.png',1),(9,9,'郑十','华为 MateBook 14',4,'192.168.1.16','2026-12-14 10:30:00',1,'深空灰 i5',0,9,'轻薄便携，续航不错','','/icon/8.png',0),(10,10,'李十三','小米 75英寸电视',5,'192.168.1.14','2026-12-15 16:20:00',1,'黑色 75英寸',4,55,'第二台了，依旧给力','/comment/10-1.jpg','/icon/10.png',1);
/*!40000 ALTER TABLE `comment` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `comment_replay`
--

DROP TABLE IF EXISTS `comment_replay`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `comment_replay` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `comment_id` bigint DEFAULT NULL,
  `member_nick_name` varchar(200) DEFAULT NULL,
  `member_icon` varchar(100) DEFAULT NULL,
  `content` text,
  `create_time` datetime DEFAULT NULL,
  `type` int DEFAULT NULL COMMENT '评论人员类型；0->会员；1->管理员',
  PRIMARY KEY (`id`),
  KEY `idx_comment_id` (`comment_id`)
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='CommentReplay';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `comment_replay`
--

LOCK TABLES `comment_replay` WRITE;
/*!40000 ALTER TABLE `comment_replay` DISABLE KEYS */;
INSERT INTO `comment_replay` VALUES (1,1,'客服小美','/admin/1.png','感谢您的支持，祝您生活愉快！','2026-12-09 11:00:00',1),(2,2,'客服小美','/admin/1.png','感谢反馈，卫星功能需在户外使用哦','2026-12-11 11:30:00',1),(3,4,'客服小美','/admin/1.png','大屏享受，感谢分享！','2026-12-12 10:00:00',1),(4,5,'运维小李','/admin/2.png','噪音问题已反馈厂家，感谢理解','2026-12-12 11:00:00',1),(5,6,'客服小美','/admin/1.png','感谢认可，期待再次光临','2026-12-08 17:00:00',1),(6,7,'张三','/icon/1.png','同款在用，确实不错','2026-12-10 12:00:00',0),(7,8,'客服小美','/admin/1.png','感谢反馈，已记录您的建议','2026-12-13 15:00:00',1),(8,10,'客服小美','/admin/1.png','老客户啦，感谢支持！','2026-12-15 17:00:00',1);
/*!40000 ALTER TABLE `comment_replay` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `company_address`
--

DROP TABLE IF EXISTS `company_address`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `company_address` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `address_name` varchar(100) DEFAULT NULL COMMENT '地址名称',
  `send_status` int DEFAULT NULL COMMENT '默认发货地址：0->否；1->是',
  `receive_status` int DEFAULT NULL COMMENT '是否默认收货地址：0->否；1->是',
  `name` varchar(200) DEFAULT NULL COMMENT '收发货人姓名',
  `phone` varchar(200) DEFAULT NULL COMMENT '收货人电话',
  `province` varchar(200) DEFAULT NULL COMMENT '省/直辖市',
  `city` varchar(200) DEFAULT NULL COMMENT '市',
  `region` varchar(200) DEFAULT NULL COMMENT '区',
  `detail_address` text COMMENT '详细地址',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='CompanyAddress';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `company_address`
--

LOCK TABLES `company_address` WRITE;
/*!40000 ALTER TABLE `company_address` DISABLE KEYS */;
INSERT INTO `company_address` VALUES (1,'北京发货仓',1,1,'仓库管理员','010-12345678','北京市','北京市','海淀区','XX路100号'),(2,'上海发货仓',0,1,'王主管','021-87654321','上海市','上海市','浦东新区','YY路200号'),(3,'广州退货仓',0,1,'陈主管','020-11223344','广东省','广州市','天河区','体育西路300号'),(4,'成都备货仓',0,0,'刘主管','028-55667788','四川省','成都市','高新区','天府大道400号');
/*!40000 ALTER TABLE `company_address` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `member`
--

DROP TABLE IF EXISTS `member`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `member` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `member_level_id` bigint DEFAULT NULL,
  `username` varchar(200) DEFAULT NULL COMMENT '用户名',
  `password` varchar(100) DEFAULT NULL COMMENT '密码',
  `nickname` varchar(200) DEFAULT NULL COMMENT '昵称',
  `phone` varchar(200) DEFAULT NULL COMMENT '手机号码',
  `status` int DEFAULT NULL COMMENT '帐号启用状态:0->禁用；1->启用',
  `create_time` datetime DEFAULT NULL COMMENT '注册时间',
  `icon` varchar(100) DEFAULT NULL COMMENT '头像',
  `gender` int DEFAULT NULL COMMENT '性别：0->未知；1->男；2->女',
  `birthday` datetime DEFAULT NULL COMMENT '生日',
  `city` varchar(200) DEFAULT NULL COMMENT '所做城市',
  `job` varchar(100) DEFAULT NULL COMMENT '职业',
  `personalized_signature` varchar(100) DEFAULT NULL COMMENT '个性签名',
  `source_type` int DEFAULT NULL COMMENT '用户来源',
  `integration` int DEFAULT NULL COMMENT '积分',
  `growth` int DEFAULT NULL COMMENT '成长值',
  `luckey_count` int DEFAULT NULL COMMENT '剩余抽奖次数',
  `history_integration` int DEFAULT NULL COMMENT '历史积分数量',
  PRIMARY KEY (`id`),
  KEY `idx_member_level_id` (`member_level_id`)
) ENGINE=InnoDB AUTO_INCREMENT=11 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Member';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `member`
--

LOCK TABLES `member` WRITE;
/*!40000 ALTER TABLE `member` DISABLE KEYS */;
INSERT INTO `member` VALUES (1,1,'zhangsan','123456','张三','13800138000',1,'2026-12-01 09:00:00','/icon/1.png',1,'1990-05-20 00:00:00','北京','工程师','热爱生活',1,500,1200,3,800),(2,2,'lisi','123456','李四','13900139000',1,'2026-11-15 14:30:00','/icon/2.png',2,'1992-08-10 00:00:00','上海','设计师','简约不简单',1,2000,6000,5,3500),(3,1,'wangwu','123456','王五','13700137000',1,'2026-12-03 10:20:00','/icon/3.png',1,'1988-03-15 00:00:00','广州','程序员','代码改变世界',0,300,800,2,500),(4,2,'zhaoliu','123456','赵六','13600136000',1,'2026-11-20 16:45:00','/icon/4.png',2,'1995-11-22 00:00:00','深圳','产品经理','追求极致',1,1800,5500,4,3000),(5,1,'sunqi','123456','孙七','13500135000',1,'2026-12-05 08:15:00','/icon/5.png',1,'1991-07-08 00:00:00','杭州','教师','教书育人',0,150,400,1,200),(6,3,'zhouba','123456','周八','13400134000',1,'2026-10-10 11:30:00','/icon/6.png',1,'1985-09-30 00:00:00','北京','金融分析师','理性投资',1,5600,22000,8,12000),(7,1,'wujiu','123456','吴九','13300133000',0,'2026-12-06 13:00:00','/icon/7.png',2,'1998-02-14 00:00:00','成都','学生','学习中',0,0,0,0,0),(8,2,'shiyi','123456','郑十','13200132000',1,'2026-11-28 09:45:00','/icon/8.png',1,'1993-12-05 00:00:00','武汉','医生','救死扶伤',1,2200,6800,6,4000),(9,1,'zheng12','123456','郑十二','13100131000',1,'2026-12-07 15:20:00','/icon/9.png',2,'1996-04-18 00:00:00','南京','运营','数据驱动',0,400,1000,2,600),(10,4,'li13','123456','李十三','13000130000',1,'2026-09-01 10:00:00','/icon/10.png',1,'1980-01-25 00:00:00','上海','企业家','简单专注',1,12000,56000,10,45000);
/*!40000 ALTER TABLE `member` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `member_level`
--

DROP TABLE IF EXISTS `member_level`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `member_level` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(200) DEFAULT NULL,
  `growth_point` int DEFAULT NULL,
  `default_status` int DEFAULT NULL COMMENT '是否为默认等级：0->不是；1->是',
  `free_freight_point` decimal(10,2) DEFAULT NULL COMMENT '免运费标准',
  `comment_growth_point` int DEFAULT NULL COMMENT '每次评价获取的成长值',
  `priviledge_free_freight` int DEFAULT NULL COMMENT '是否有免邮特权',
  `priviledge_sign_in` int DEFAULT NULL COMMENT '是否有签到特权',
  `priviledge_comment` int DEFAULT NULL COMMENT '是否有评论获奖励特权',
  `priviledge_promotion` int DEFAULT NULL COMMENT '是否有专享活动特权',
  `priviledge_member_price` int DEFAULT NULL COMMENT '是否有会员价格特权',
  `priviledge_birthday` int DEFAULT NULL COMMENT '是否有生日特权',
  `note` text,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='MemberLevel';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `member_level`
--

LOCK TABLES `member_level` WRITE;
/*!40000 ALTER TABLE `member_level` DISABLE KEYS */;
INSERT INTO `member_level` VALUES (1,'普通会员',0,1,0.00,5,0,1,1,0,0,0,'注册即成为普通会员'),(2,'黄金会员',5000,0,99.00,10,1,1,1,1,1,1,'累计成长值5000升级'),(3,'铂金会员',20000,0,199.00,15,1,1,1,1,1,1,'累计成长值20000升级'),(4,'钻石会员',50000,0,299.00,20,1,1,1,1,1,1,'累计成长值50000升级');
/*!40000 ALTER TABLE `member_level` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `member_receive_address`
--

DROP TABLE IF EXISTS `member_receive_address`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `member_receive_address` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `member_id` bigint DEFAULT NULL,
  `name` varchar(200) DEFAULT NULL COMMENT '收货人名称',
  `phone_number` varchar(200) DEFAULT NULL,
  `default_status` int DEFAULT NULL COMMENT '是否为默认',
  `post_code` varchar(100) DEFAULT NULL COMMENT '邮政编码',
  `province` varchar(200) DEFAULT NULL COMMENT '省份/直辖市',
  `city` varchar(200) DEFAULT NULL COMMENT '城市',
  `region` varchar(200) DEFAULT NULL COMMENT '区',
  `detail_address` text COMMENT '详细地址(街道)',
  PRIMARY KEY (`id`),
  KEY `idx_member_id` (`member_id`)
) ENGINE=InnoDB AUTO_INCREMENT=13 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='MemberReceiveAddress';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `member_receive_address`
--

LOCK TABLES `member_receive_address` WRITE;
/*!40000 ALTER TABLE `member_receive_address` DISABLE KEYS */;
INSERT INTO `member_receive_address` VALUES (1,1,'张三','13800138000',1,'100000','北京市','北京市','朝阳区','XX路1号'),(2,1,'张三','13800138000',0,'100000','北京市','北京市','海淀区','YY路5号'),(3,2,'李四','13900139000',1,'200000','上海市','上海市','浦东新区','YY路2号'),(4,3,'王五','13700137000',1,'510000','广东省','广州市','天河区','体育西路100号'),(5,4,'赵六','13600136000',1,'518000','广东省','深圳市','南山区','科技园路8号'),(6,5,'孙七','13500135000',1,'310000','浙江省','杭州市','西湖区','文三路66号'),(7,6,'周八','13400134000',1,'100000','北京市','北京市','朝阳区','建国路88号'),(8,6,'周八','13400134000',0,'100000','北京市','北京市','西城区','金融街10号'),(9,7,'吴九','13300133000',1,'610000','四川省','成都市','高新区','天府大道1号'),(10,8,'郑十','13200132000',1,'430000','湖北省','武汉市','江汉区','解放大道33号'),(11,9,'郑十二','13100131000',1,'210000','江苏省','南京市','鼓楼区','中山北路12号'),(12,10,'李十三','13000130000',1,'200000','上海市','上海市','静安区','南京西路99号');
/*!40000 ALTER TABLE `member_receive_address` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `order`
--

DROP TABLE IF EXISTS `order`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `order` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '订单id',
  `member_id` bigint DEFAULT NULL,
  `coupon_id` bigint DEFAULT NULL,
  `order_sn` varchar(200) DEFAULT NULL COMMENT '订单编号',
  `create_time` datetime DEFAULT NULL COMMENT '提交时间',
  `member_username` varchar(100) DEFAULT NULL COMMENT '用户帐号',
  `total_amount` decimal(10,2) DEFAULT NULL COMMENT '订单总金额',
  `pay_amount` decimal(10,2) DEFAULT NULL COMMENT '应付金额（实际支付金额）',
  `freight_amount` decimal(10,2) DEFAULT NULL COMMENT '运费金额',
  `promotion_amount` decimal(10,2) DEFAULT NULL COMMENT '促销优化金额（促销价、满减、阶梯价）',
  `integration_amount` decimal(10,2) DEFAULT NULL COMMENT '积分抵扣金额',
  `coupon_amount` decimal(10,2) DEFAULT NULL COMMENT '优惠券抵扣金额',
  `discount_amount` decimal(10,2) DEFAULT NULL COMMENT '管理员后台调整订单使用的折扣金额',
  `pay_type` int DEFAULT NULL COMMENT '支付方式：0->未支付；1->支付宝；2->微信',
  `source_type` int DEFAULT NULL COMMENT '订单来源：0->PC订单；1->app订单',
  `status` int DEFAULT NULL COMMENT '订单状态：0->待付款；1->待发货；2->已发货；3->已完成；4->已关闭；5->无效订单',
  `order_type` int DEFAULT NULL COMMENT '订单类型：0->正常订单；1->秒杀订单',
  `delivery_company` varchar(100) DEFAULT NULL COMMENT '物流公司(配送方式)',
  `delivery_sn` varchar(200) DEFAULT NULL COMMENT '物流单号',
  `auto_confirm_day` int DEFAULT NULL COMMENT '自动确认时间（天）',
  `integration` int DEFAULT NULL COMMENT '可以获得的积分',
  `growth` int DEFAULT NULL COMMENT '可以活动的成长值',
  `promotion_info` text COMMENT '活动信息',
  `bill_type` int DEFAULT NULL COMMENT '发票类型：0->不开发票；1->电子发票；2->纸质发票',
  `bill_header` varchar(100) DEFAULT NULL COMMENT '发票抬头',
  `bill_content` varchar(100) DEFAULT NULL COMMENT '发票内容',
  `bill_receiver_phone` varchar(100) DEFAULT NULL COMMENT '收票人电话',
  `bill_receiver_email` varchar(100) DEFAULT NULL COMMENT '收票人邮箱',
  `receiver_name` varchar(200) DEFAULT NULL COMMENT '收货人姓名',
  `receiver_phone` varchar(200) DEFAULT NULL COMMENT '收货人电话',
  `receiver_post_code` varchar(100) DEFAULT NULL COMMENT '收货人邮编',
  `receiver_province` varchar(200) DEFAULT NULL COMMENT '省份/直辖市',
  `receiver_city` varchar(200) DEFAULT NULL COMMENT '城市',
  `receiver_region` varchar(200) DEFAULT NULL COMMENT '区',
  `receiver_detail_address` varchar(200) DEFAULT NULL COMMENT '详细地址',
  `note` text COMMENT '订单备注',
  `confirm_status` int DEFAULT NULL COMMENT '确认收货状态：0->未确认；1->已确认',
  `delete_status` int DEFAULT NULL COMMENT '删除状态：0->未删除；1->已删除',
  `use_integration` int DEFAULT NULL COMMENT '下单时使用的积分',
  `payment_time` datetime DEFAULT NULL COMMENT '支付时间',
  `delivery_time` datetime DEFAULT NULL COMMENT '发货时间',
  `receive_time` datetime DEFAULT NULL COMMENT '确认收货时间',
  `comment_time` datetime DEFAULT NULL COMMENT '评价时间',
  `modify_time` datetime DEFAULT NULL COMMENT '修改时间',
  PRIMARY KEY (`id`),
  KEY `idx_member_id` (`member_id`),
  KEY `idx_coupon_id` (`coupon_id`)
) ENGINE=InnoDB AUTO_INCREMENT=11 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='Order';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `order`
--

LOCK TABLES `order` WRITE;
/*!40000 ALTER TABLE `order` DISABLE KEYS */;
INSERT INTO `order` VALUES (1,1,NULL,'202612080001','2026-12-08 09:55:00','zhangsan',2499.00,2499.00,0.00,0.00,0.00,0.00,0.00,1,0,2,0,'顺丰速运','SF1234567890',15,25,50,'',0,'','','','','张三','13800138000','100000','北京市','北京市','朝阳区','XX路1号','',0,0,0,'2026-12-08 10:00:00','2026-12-08 14:00:00',NULL,NULL,'2026-12-08 14:00:00'),(2,2,NULL,'202612080002','2026-12-08 10:10:00','lisi',5999.00,5999.00,0.00,0.00,0.00,0.00,0.00,2,0,3,0,'京东物流','JD9876543210',15,60,120,'',0,'','','','','李四','13900139000','100000','上海市','上海市','浦东新区','YY路2号','',1,0,0,'2026-12-08 10:12:00','2026-12-08 16:00:00','2026-12-10 09:30:00','2026-12-11 10:00:00','2026-12-10 09:30:00'),(3,3,NULL,'202612080003','2026-12-08 11:20:00','wangwu',8999.00,8999.00,0.00,0.00,0.00,0.00,0.00,0,0,0,0,'','',15,90,180,'',0,'','','','','王五','13700137000','100000','广东省','广州市','天河区','体育西路100号','',0,0,0,NULL,NULL,NULL,NULL,NULL),(4,4,NULL,'202612080004','2026-12-08 13:05:00','zhaoliu',4599.00,4599.00,0.00,0.00,0.00,0.00,0.00,1,0,1,0,'','',15,45,90,'',0,'','','','','赵六','13600136000','100000','广东省','深圳市','南山区','科技园路8号','',0,0,0,'2026-12-08 13:10:00',NULL,NULL,NULL,'2026-12-08 13:10:00'),(5,5,NULL,'202612080005','2026-12-07 09:40:00','sunqi',3299.00,3199.00,0.00,100.00,0.00,0.00,0.00,2,0,3,0,'中通快递','ZT5566778899',15,30,60,'',0,'','','','','孙七','13500135000','100000','浙江省','杭州市','西湖区','文三路66号','',1,0,0,'2026-12-07 09:45:00','2026-12-07 17:00:00','2026-12-09 11:00:00','2026-12-09 15:00:00','2026-12-09 11:00:00'),(6,6,NULL,'202612080006','2026-12-07 15:30:00','zhouba',6898.00,6898.00,0.00,0.00,0.00,0.00,0.00,1,0,3,0,'顺丰速运','SF1112223334',15,80,160,'',0,'','','','','周八','13400134000','100000','北京市','北京市','朝阳区','建国路88号','',1,0,0,'2026-12-07 15:35:00','2026-12-08 10:00:00','2026-12-10 14:00:00','2026-12-12 09:00:00','2026-12-10 14:00:00'),(7,7,NULL,'202612080007','2026-12-06 20:15:00','wujiu',4499.00,4499.00,0.00,0.00,0.00,0.00,0.00,0,0,4,0,'','',15,0,0,'',0,'','','','','吴九','13300133000','100000','四川省','成都市','高新区','天府大道1号','超时未支付自动关闭',0,0,0,NULL,NULL,NULL,NULL,'2026-12-06 20:45:00'),(8,8,NULL,'202612080008','2026-12-06 10:00:00','shiyi',6299.00,6299.00,0.00,0.00,0.00,0.00,0.00,2,0,2,0,'京东物流','JD4455667788',15,62,125,'',0,'','','','','郑十','13200132000','100000','湖北省','武汉市','江汉区','解放大道33号','',0,0,0,'2026-12-06 10:05:00','2026-12-06 18:00:00',NULL,NULL,'2026-12-06 18:00:00'),(9,9,NULL,'202612080009','2026-12-08 14:20:00','zheng12',3999.00,3899.00,0.00,0.00,0.00,100.00,0.00,1,0,1,0,'','',15,39,78,'',0,'','','','','郑十二','13100131000','100000','江苏省','南京市','鼓楼区','中山北路12号','',0,0,0,'2026-12-08 14:25:00',NULL,NULL,NULL,'2026-12-08 14:25:00'),(10,10,NULL,'202612080010','2026-12-05 11:30:00','li13',10999.00,10999.00,0.00,0.00,0.00,0.00,0.00,1,0,3,0,'顺丰速运','SF9988776655',15,110,220,'',0,'','','','','李十三','13000130000','100000','上海市','上海市','静安区','南京西路99号','',1,0,0,'2026-12-05 11:35:00','2026-12-05 19:00:00','2026-12-07 10:00:00','2026-12-08 16:00:00','2026-12-07 10:00:00');
/*!40000 ALTER TABLE `order` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `order_detail`
--

DROP TABLE IF EXISTS `order_detail`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `order_detail` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `order_id` bigint DEFAULT NULL COMMENT '订单id',
  `order_sn` varchar(200) DEFAULT NULL COMMENT '订单编号',
  `product_id` bigint DEFAULT NULL,
  `product_pic` varchar(200) DEFAULT NULL,
  `product_name` varchar(200) DEFAULT NULL,
  `product_brand` varchar(100) DEFAULT NULL,
  `product_sn` varchar(100) DEFAULT NULL,
  `product_price` decimal(10,2) DEFAULT NULL COMMENT '销售价格',
  `product_quantity` int DEFAULT NULL COMMENT '购买数量',
  `product_sku_id` bigint DEFAULT NULL COMMENT '商品sku编号',
  `product_sku_code` varchar(200) DEFAULT NULL COMMENT '商品sku条码',
  `product_category_id` bigint DEFAULT NULL COMMENT '商品分类id',
  `sp1` varchar(100) DEFAULT NULL COMMENT '商品的销售属性',
  `sp2` varchar(100) DEFAULT NULL,
  `sp3` varchar(100) DEFAULT NULL,
  `promotion_name` varchar(100) DEFAULT NULL COMMENT '商品促销名称',
  `promotion_amount` decimal(10,2) DEFAULT NULL COMMENT '商品促销分解金额',
  `coupon_amount` decimal(10,2) DEFAULT NULL COMMENT '优惠券优惠分解金额',
  `integration_amount` decimal(10,2) DEFAULT NULL COMMENT '积分优惠分解金额',
  `real_amount` decimal(10,2) DEFAULT NULL COMMENT '该商品经过优惠后的分解金额',
  `gift_integration` int DEFAULT NULL,
  `gift_growth` int DEFAULT NULL,
  `product_attr` text COMMENT '商品销售属性:[{"key":"颜色","value":"颜色"},{"key":"容量","value":"4G"}]',
  PRIMARY KEY (`id`),
  KEY `idx_order_id` (`order_id`),
  KEY `idx_product_id` (`product_id`),
  KEY `idx_product_sku_id` (`product_sku_id`),
  KEY `idx_product_category_id` (`product_category_id`)
) ENGINE=InnoDB AUTO_INCREMENT=12 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='OrderDetail';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `order_detail`
--

LOCK TABLES `order_detail` WRITE;
/*!40000 ALTER TABLE `order_detail` DISABLE KEYS */;
INSERT INTO `order_detail` VALUES (1,1,'202612080001',1,'/images/sku/1.jpg','小米电视 5','小米','P001',2499.00,1,1,'SKU001',1,'黑色','55英寸','','',0.00,0.00,0.00,2499.00,25,50,'[{\"key\":\"颜色\",\"value\":\"黑色\"}]'),(2,2,'202612080002',2,'/images/sku/3.jpg','华为 Mate 60','华为','P002',5999.00,1,3,'SKU003',6,'雅丹黑','256GB','','',0.00,0.00,0.00,5999.00,60,120,'[]'),(3,3,'202612080003',4,'/images/sku/7.jpg','联想拯救者 Y9000P','联想','P004',8999.00,1,7,'SKU007',7,'黑色','RTX4060','','',0.00,0.00,0.00,8999.00,90,180,'[]'),(4,4,'202612080004',3,'/images/sku/5.jpg','海尔对开门冰箱','海尔','P003',4599.00,1,5,'SKU005',3,'银灰','500L','','',0.00,0.00,0.00,4599.00,45,90,'[]'),(5,5,'202612080005',5,'/images/sku/9.jpg','美的滚筒洗衣机','美的','P005',3299.00,1,9,'SKU009',5,'白色','10kg','','满减活动',100.00,0.00,0.00,3199.00,30,60,'[]'),(6,6,'202612080006',10,'/images/sku/19.jpg','小米 75英寸电视','小米','P010',3999.00,1,19,'SKU019',1,'黑色','75英寸','','',0.00,0.00,0.00,3999.00,40,80,'[]'),(7,6,'202612080006',8,'/images/sku/15.jpg','格力壁挂空调','格力','P008',2899.00,1,15,'SKU015',4,'白色','1.5匹','','',0.00,0.00,0.00,2899.00,40,80,'[]'),(8,7,'202612080007',6,'/images/sku/12.jpg','OPPO Find X6','OPPO','P006',4499.00,1,12,'SKU012',6,'飞泉绿','标准版','','',0.00,0.00,0.00,4499.00,0,0,'[]'),(9,8,'202612080008',9,'/images/sku/17.jpg','华为 MateBook 14','华为','P009',6299.00,1,17,'SKU017',8,'深空灰','i5','','',0.00,0.00,0.00,6299.00,62,125,'[]'),(10,9,'202612080009',10,'/images/sku/19.jpg','小米 75英寸电视','小米','P010',3999.00,1,19,'SKU019',1,'黑色','75英寸','','',0.00,100.00,0.00,3899.00,39,78,'[]'),(11,10,'202612080010',4,'/images/sku/8.jpg','联想拯救者 Y9000P','联想','P004',10999.00,1,8,'SKU008',7,'黑色','i9','','',0.00,0.00,0.00,10999.00,110,220,'[]');
/*!40000 ALTER TABLE `order_detail` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `payment_info`
--

DROP TABLE IF EXISTS `payment_info`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `payment_info` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `order_sn` varchar(200) DEFAULT NULL COMMENT '对外业务编号',
  `order_id` varchar(100) DEFAULT NULL COMMENT '订单编号',
  `alipay_trade_no` varchar(100) DEFAULT NULL COMMENT '支付宝交易编号',
  `total_amount` decimal(10,2) DEFAULT NULL COMMENT '支付金额',
  `subject` varchar(100) DEFAULT NULL COMMENT '交易内容',
  `payment_status` varchar(100) DEFAULT NULL COMMENT '支付状态',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `confirm_time` datetime DEFAULT NULL COMMENT '创建时间',
  `callback_content` text COMMENT '回调信息',
  `callback_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_order_id` (`order_id`)
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='PaymentInfo';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `payment_info`
--

LOCK TABLES `payment_info` WRITE;
/*!40000 ALTER TABLE `payment_info` DISABLE KEYS */;
INSERT INTO `payment_info` VALUES (1,'202612080001','1','ALIPAY202612080001',2499.00,'小米电视5','2','2026-12-08 10:00:00','2026-12-08 10:00:05','success','2026-12-08 10:00:05'),(2,'202612080002','2','ALIPAY202612080002',5999.00,'华为Mate60','2','2026-12-08 10:12:00','2026-12-08 10:12:04','success','2026-12-08 10:12:04'),(3,'202612080004','4','ALIPAY202612080004',4599.00,'海尔对开门冰箱','2','2026-12-08 13:10:00','2026-12-08 13:10:03','success','2026-12-08 13:10:03'),(4,'202612080005','5','ALIPAY202612080005',3199.00,'美的滚筒洗衣机','2','2026-12-07 09:45:00','2026-12-07 09:45:06','success','2026-12-07 09:45:06'),(5,'202612080006','6','ALIPAY202612080006',6898.00,'小米电视+格力空调','2','2026-12-07 15:35:00','2026-12-07 15:35:05','success','2026-12-07 15:35:05'),(6,'202612080008','8','ALIPAY202612080008',6299.00,'华为MateBook 14','2','2026-12-06 10:05:00','2026-12-06 10:05:04','success','2026-12-06 10:05:04'),(7,'202612080009','9','ALIPAY202612080009',3899.00,'小米 75英寸电视','2','2026-12-08 14:25:00','2026-12-08 14:25:03','success','2026-12-08 14:25:03'),(8,'202612080010','10','ALIPAY202612080010',10999.00,'联想拯救者Y9000P','2','2026-12-05 11:35:00','2026-12-05 11:35:05','success','2026-12-05 11:35:05');
/*!40000 ALTER TABLE `payment_info` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `product_image`
--

DROP TABLE IF EXISTS `product_image`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `product_image` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `product_id` bigint DEFAULT NULL COMMENT '商品id',
  `img_name` varchar(200) DEFAULT NULL COMMENT '图片名称',
  `img_url` varchar(200) DEFAULT NULL COMMENT '图片路径',
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`)
) ENGINE=InnoDB AUTO_INCREMENT=21 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='ProductImage';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `product_image`
--

LOCK TABLES `product_image` WRITE;
/*!40000 ALTER TABLE `product_image` DISABLE KEYS */;
INSERT INTO `product_image` VALUES (1,1,'正面图','/images/product/1-1.jpg'),(2,1,'细节图','/images/product/1-2.jpg'),(3,2,'正面图','/images/product/2-1.jpg'),(4,2,'细节图','/images/product/2-2.jpg'),(5,3,'正面图','/images/product/3-1.jpg'),(6,3,'细节图','/images/product/3-2.jpg'),(7,4,'正面图','/images/product/4-1.jpg'),(8,4,'细节图','/images/product/4-2.jpg'),(9,5,'正面图','/images/product/5-1.jpg'),(10,5,'细节图','/images/product/5-2.jpg'),(11,6,'正面图','/images/product/6-1.jpg'),(12,6,'细节图','/images/product/6-2.jpg'),(13,7,'正面图','/images/product/7-1.jpg'),(14,7,'细节图','/images/product/7-2.jpg'),(15,8,'正面图','/images/product/8-1.jpg'),(16,8,'细节图','/images/product/8-2.jpg'),(17,9,'正面图','/images/product/9-1.jpg'),(18,9,'细节图','/images/product/9-2.jpg'),(19,10,'正面图','/images/product/10-1.jpg'),(20,10,'细节图','/images/product/10-2.jpg');
/*!40000 ALTER TABLE `product_image` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `product_info`
--

DROP TABLE IF EXISTS `product_info`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `product_info` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '商品id',
  `product_name` varchar(200) DEFAULT NULL,
  `description` varchar(100) DEFAULT NULL COMMENT '商品描述(后台简述）',
  `catalog3_id` bigint DEFAULT NULL COMMENT '三级分类id',
  `tm_id` bigint DEFAULT NULL COMMENT '品牌id',
  PRIMARY KEY (`id`),
  KEY `idx_catalog3_id` (`catalog3_id`),
  KEY `idx_tm_id` (`tm_id`)
) ENGINE=InnoDB AUTO_INCREMENT=11 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='ProductInfo';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `product_info`
--

LOCK TABLES `product_info` WRITE;
/*!40000 ALTER TABLE `product_info` DISABLE KEYS */;
INSERT INTO `product_info` VALUES (1,'小米电视 5','55英寸 4K 超高清 智能电视',1,1),(2,'华为 Mate 60','旗舰智能手机 卫星通信',6,2),(3,'海尔对开门冰箱','501L 大容量 风冷无霜',3,3),(4,'联想拯救者 Y9000P','高性能游戏本 RTX4060',7,4),(5,'美的滚筒洗衣机','10kg 变频 洗烘一体',5,5),(6,'OPPO Find X6','哈苏影像 旗舰手机',6,6),(7,'海信曲面电视','65英寸 4K 曲面屏',2,7),(8,'格力壁挂空调','1.5匹 变频 冷暖',4,8),(9,'华为 MateBook 14','2K 触控屏 轻薄本',8,2),(10,'小米 75英寸电视','4K 超高清 大屏电视',1,1);
/*!40000 ALTER TABLE `product_info` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `product_sale_attr`
--

DROP TABLE IF EXISTS `product_sale_attr`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `product_sale_attr` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT 'id',
  `product_id` bigint DEFAULT NULL COMMENT '商品id',
  `sale_attr_id` bigint DEFAULT NULL COMMENT '销售属性id',
  `sale_attr_name` varchar(100) DEFAULT NULL COMMENT '销售属性名称(冗余)',
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`),
  KEY `idx_sale_attr_id` (`sale_attr_id`)
) ENGINE=InnoDB AUTO_INCREMENT=21 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='ProductSaleAttr';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `product_sale_attr`
--

LOCK TABLES `product_sale_attr` WRITE;
/*!40000 ALTER TABLE `product_sale_attr` DISABLE KEYS */;
INSERT INTO `product_sale_attr` VALUES (1,1,1,'颜色'),(2,1,3,'尺寸'),(3,2,1,'颜色'),(4,2,2,'版本'),(5,3,4,'容量'),(6,3,1,'颜色'),(7,4,5,'内存'),(8,4,2,'版本'),(9,5,4,'容量'),(10,5,1,'颜色'),(11,6,1,'颜色'),(12,6,2,'版本'),(13,7,3,'尺寸'),(14,7,1,'颜色'),(15,8,1,'颜色'),(16,8,3,'尺寸'),(17,9,5,'内存'),(18,9,2,'版本'),(19,10,3,'尺寸'),(20,10,1,'颜色');
/*!40000 ALTER TABLE `product_sale_attr` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `product_sale_attr_value`
--

DROP TABLE IF EXISTS `product_sale_attr_value`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `product_sale_attr_value` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT 'id',
  `product_id` bigint DEFAULT NULL COMMENT '商品id',
  `sale_attr_id` bigint DEFAULT NULL COMMENT '销售属性id',
  `sale_attr_value_name` varchar(100) DEFAULT NULL COMMENT '销售属性值名称',
  `is_checked` int DEFAULT NULL COMMENT '存储sku的选中状态，1代表被选中，0代表不被选中',
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`),
  KEY `idx_sale_attr_id` (`sale_attr_id`)
) ENGINE=InnoDB AUTO_INCREMENT=29 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='ProductSaleAttrValue';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `product_sale_attr_value`
--

LOCK TABLES `product_sale_attr_value` WRITE;
/*!40000 ALTER TABLE `product_sale_attr_value` DISABLE KEYS */;
INSERT INTO `product_sale_attr_value` VALUES (1,1,1,'黑色',1),(2,1,1,'银色',0),(3,1,3,'55英寸',1),(4,1,3,'65英寸',0),(5,2,1,'雅丹黑',1),(6,2,1,'白玉银',0),(7,2,2,'256GB',1),(8,2,2,'512GB',0),(9,3,4,'500L',1),(10,3,4,'600L',0),(11,3,1,'银灰',1),(12,4,5,'16GB',1),(13,4,2,'RTX4060',1),(14,5,4,'10kg',1),(15,5,4,'12kg',0),(16,5,1,'白色',1),(17,6,1,'星空黑',1),(18,6,1,'飞泉绿',0),(19,6,2,'标准版',1),(20,7,3,'65英寸',1),(21,7,3,'75英寸',0),(22,7,1,'黑色',1),(23,8,1,'白色',1),(24,8,3,'1.5匹',1),(25,9,5,'16GB',1),(26,9,2,'i5',1),(27,10,3,'75英寸',1),(28,10,1,'黑色',1);
/*!40000 ALTER TABLE `product_sale_attr_value` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `product_verify_record`
--

DROP TABLE IF EXISTS `product_verify_record`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `product_verify_record` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `product_id` bigint DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `vertify_man` varchar(100) DEFAULT NULL COMMENT '审核人',
  `status` int DEFAULT NULL,
  `detail` text COMMENT '反馈详情',
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`)
) ENGINE=InnoDB AUTO_INCREMENT=11 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='ProductVertifyRecord';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `product_verify_record`
--

LOCK TABLES `product_verify_record` WRITE;
/*!40000 ALTER TABLE `product_verify_record` DISABLE KEYS */;
INSERT INTO `product_verify_record` VALUES (1,1,'2026-11-20 10:00:00','admin',1,'审核通过'),(2,2,'2026-11-21 11:20:00','admin',1,'审核通过'),(3,3,'2026-11-22 09:30:00','admin',1,'审核通过'),(4,4,'2026-11-23 14:15:00','admin',1,'审核通过'),(5,5,'2026-11-24 16:40:00','admin',1,'审核通过'),(6,6,'2026-11-25 10:05:00','admin',2,'图片需补充，重新提交后通过'),(7,7,'2026-11-26 13:50:00','admin',1,'审核通过'),(8,8,'2026-11-27 15:10:00','admin',1,'审核通过'),(9,9,'2026-11-28 11:30:00','admin',1,'审核通过'),(10,10,'2026-11-29 09:45:00','admin',1,'审核通过');
/*!40000 ALTER TABLE `product_verify_record` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `shop_message`
--

DROP TABLE IF EXISTS `shop_message`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `shop_message` (
  `messagae_id` int NOT NULL AUTO_INCREMENT COMMENT '消息id（对应 pojo.messagaeId，原拼写）',
  `message_content` text COMMENT '存储json格式',
  `exchange_name` varchar(100) DEFAULT NULL COMMENT '交换机名',
  `message_routing_key` varchar(100) DEFAULT NULL COMMENT '消息路由键',
  `exchange_routing_key` varchar(100) DEFAULT NULL COMMENT '交换机路由键',
  `message_status` int DEFAULT NULL COMMENT '0-新建 1-已发送 3-已抵达 4-已消费',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`messagae_id`)
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='ShopMessage';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `shop_message`
--

LOCK TABLES `shop_message` WRITE;
/*!40000 ALTER TABLE `shop_message` DISABLE KEYS */;
INSERT INTO `shop_message` VALUES (1,'{\"orderSn\":\"202612080001\",\"event\":\"ORDER_PAID\"}','shop.order.exchange','order.paid','order.paid.status',1,'2026-12-08 10:00:00','2026-12-08 10:00:05'),(2,'{\"orderSn\":\"202612080002\",\"event\":\"ORDER_PAID\"}','shop.order.exchange','order.paid','order.paid.status',3,'2026-12-08 10:12:00','2026-12-08 10:12:10'),(3,'{\"orderSn\":\"202612080004\",\"event\":\"ORDER_PAID\"}','shop.order.exchange','order.paid','order.paid.status',3,'2026-12-08 13:10:00','2026-12-08 13:10:08'),(4,'{\"orderSn\":\"202612080005\",\"event\":\"ORDER_PAID\"}','shop.order.exchange','order.paid','order.paid.status',4,'2026-12-07 09:45:00','2026-12-07 09:45:12'),(5,'{\"orderSn\":\"202612080006\",\"event\":\"ORDER_PAID\"}','shop.order.exchange','order.paid','order.paid.status',4,'2026-12-07 15:35:00','2026-12-07 15:35:15'),(6,'{\"orderSn\":\"202612080010\",\"event\":\"ORDER_PAID\"}','shop.order.exchange','order.paid','order.paid.status',4,'2026-12-05 11:35:00','2026-12-05 11:35:10');
/*!40000 ALTER TABLE `shop_message` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `sku_attr_value`
--

DROP TABLE IF EXISTS `sku_attr_value`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sku_attr_value` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `attr_id` bigint DEFAULT NULL COMMENT '属性id（冗余)',
  `value_id` bigint DEFAULT NULL COMMENT '属性值id',
  `sku_id` bigint DEFAULT NULL COMMENT 'skuid',
  PRIMARY KEY (`id`),
  KEY `idx_attr_id` (`attr_id`),
  KEY `idx_value_id` (`value_id`),
  KEY `idx_sku_id` (`sku_id`)
) ENGINE=InnoDB AUTO_INCREMENT=23 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='SkuAttrValue';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sku_attr_value`
--

LOCK TABLES `sku_attr_value` WRITE;
/*!40000 ALTER TABLE `sku_attr_value` DISABLE KEYS */;
INSERT INTO `sku_attr_value` VALUES (1,1,1,1),(2,1,2,2),(3,3,6,3),(4,3,8,4),(5,6,14,5),(6,6,15,6),(7,8,18,7),(8,8,19,8),(9,6,14,9),(10,6,15,10),(11,3,6,11),(12,3,7,12),(13,1,2,13),(14,1,3,14),(15,6,14,15),(16,6,15,16),(17,8,18,17),(18,8,19,18),(19,1,3,19),(20,2,5,20);
/*!40000 ALTER TABLE `sku_attr_value` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `sku_image`
--

DROP TABLE IF EXISTS `sku_image`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sku_image` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `sku_id` bigint DEFAULT NULL COMMENT '商品id',
  `img_name` varchar(200) DEFAULT NULL COMMENT '图片名称（冗余）',
  `img_url` varchar(200) DEFAULT NULL COMMENT '图片路径(冗余)',
  `product_img_id` bigint DEFAULT NULL,
  `is_default` varchar(100) DEFAULT NULL COMMENT '是否默认',
  PRIMARY KEY (`id`),
  KEY `idx_sku_id` (`sku_id`),
  KEY `idx_product_img_id` (`product_img_id`)
) ENGINE=InnoDB AUTO_INCREMENT=43 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='SkuImage';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sku_image`
--

LOCK TABLES `sku_image` WRITE;
/*!40000 ALTER TABLE `sku_image` DISABLE KEYS */;
INSERT INTO `sku_image` VALUES (1,1,'正面','/images/sku/1.jpg',NULL,'1'),(2,1,'背面','/images/sku/1-b.jpg',NULL,'0'),(3,2,'正面','/images/sku/2.jpg',NULL,'1'),(4,2,'背面','/images/sku/2-b.jpg',NULL,'0'),(5,3,'正面','/images/sku/3.jpg',NULL,'1'),(6,3,'背面','/images/sku/3-b.jpg',NULL,'0'),(7,4,'正面','/images/sku/4.jpg',NULL,'1'),(8,4,'背面','/images/sku/4-b.jpg',NULL,'0'),(9,5,'正面','/images/sku/5.jpg',NULL,'1'),(10,5,'背面','/images/sku/5-b.jpg',NULL,'0'),(11,6,'正面','/images/sku/6.jpg',NULL,'1'),(12,6,'背面','/images/sku/6-b.jpg',NULL,'0'),(13,7,'正面','/images/sku/7.jpg',NULL,'1'),(14,7,'背面','/images/sku/7-b.jpg',NULL,'0'),(15,8,'正面','/images/sku/8.jpg',NULL,'1'),(16,8,'背面','/images/sku/8-b.jpg',NULL,'0'),(17,9,'正面','/images/sku/9.jpg',NULL,'1'),(18,9,'背面','/images/sku/9-b.jpg',NULL,'0'),(19,10,'正面','/images/sku/10.jpg',NULL,'1'),(20,10,'背面','/images/sku/10-b.jpg',NULL,'0'),(21,11,'正面','/images/sku/11.jpg',NULL,'1'),(22,11,'背面','/images/sku/11-b.jpg',NULL,'0'),(23,12,'正面','/images/sku/12.jpg',NULL,'1'),(24,12,'背面','/images/sku/12-b.jpg',NULL,'0'),(25,13,'正面','/images/sku/13.jpg',NULL,'1'),(26,13,'背面','/images/sku/13-b.jpg',NULL,'0'),(27,14,'正面','/images/sku/14.jpg',NULL,'1'),(28,14,'背面','/images/sku/14-b.jpg',NULL,'0'),(29,15,'正面','/images/sku/15.jpg',NULL,'1'),(30,15,'背面','/images/sku/15-b.jpg',NULL,'0'),(31,16,'正面','/images/sku/16.jpg',NULL,'1'),(32,16,'背面','/images/sku/16-b.jpg',NULL,'0'),(33,17,'正面','/images/sku/17.jpg',NULL,'1'),(34,17,'背面','/images/sku/17-b.jpg',NULL,'0'),(35,18,'正面','/images/sku/18.jpg',NULL,'1'),(36,18,'背面','/images/sku/18-b.jpg',NULL,'0'),(37,19,'正面','/images/sku/19.jpg',NULL,'1'),(38,19,'背面','/images/sku/19-b.jpg',NULL,'0'),(39,20,'正面','/images/sku/20.jpg',NULL,'1'),(40,20,'背面','/images/sku/20-b.jpg',NULL,'0');
/*!40000 ALTER TABLE `sku_image` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `sku_info`
--

DROP TABLE IF EXISTS `sku_info`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sku_info` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '库存id(itemID)',
  `product_id` bigint DEFAULT NULL,
  `price` double DEFAULT NULL COMMENT '价格',
  `sku_name` varchar(200) DEFAULT NULL COMMENT 'sku名称',
  `sku_desc` varchar(200) DEFAULT NULL COMMENT '商品规格描述',
  `weight` double DEFAULT NULL,
  `tm_id` bigint DEFAULT NULL COMMENT '品牌(冗余)',
  `catalog3_id` bigint DEFAULT NULL COMMENT '三级分类id（冗余)',
  `sku_default_img` varchar(200) DEFAULT NULL COMMENT '默认显示图片(冗余)',
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`),
  KEY `idx_tm_id` (`tm_id`),
  KEY `idx_catalog3_id` (`catalog3_id`)
) ENGINE=InnoDB AUTO_INCREMENT=22 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='SkuInfo';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sku_info`
--

LOCK TABLES `sku_info` WRITE;
/*!40000 ALTER TABLE `sku_info` DISABLE KEYS */;
INSERT INTO `sku_info` VALUES (1,1,2499,'小米电视5 55英寸 黑色','4K超高清 智能电视',15.5,1,1,'/images/sku/1.jpg'),(2,1,2899,'小米电视5 65英寸 黑色','4K超高清 智能电视',20,1,1,'/images/sku/2.jpg'),(3,2,5999,'华为Mate60 雅丹黑 256GB','旗舰手机 卫星通信',0.2,2,6,'/images/sku/3.jpg'),(4,2,6499,'华为Mate60 白玉银 512GB','旗舰手机 卫星通信',0.2,2,6,'/images/sku/4.jpg'),(5,3,4599,'海尔对开门冰箱 501L 银灰','风冷无霜 大容量',95,3,3,'/images/sku/5.jpg'),(6,3,5299,'海尔对开门冰箱 601L 白色','风冷无霜 大容量',105,3,3,'/images/sku/6.jpg'),(7,4,8999,'拯救者Y9000P i7 16G 512G','RTX4060 高性能游戏本',2.5,4,7,'/images/sku/7.jpg'),(8,4,10999,'拯救者Y9000P i9 16G 1T','RTX4060 高性能游戏本',2.5,4,7,'/images/sku/8.jpg'),(9,5,3299,'美的滚筒洗衣机 10kg 白色','变频 洗烘一体',68,5,5,'/images/sku/9.jpg'),(10,5,3799,'美的滚筒洗衣机 12kg 银色','变频 洗烘一体',72,5,5,'/images/sku/10.jpg'),(11,6,4499,'OPPO Find X6 星空黑','哈苏影像 旗舰手机',0.2,6,6,'/images/sku/11.jpg'),(12,6,4499,'OPPO Find X6 飞泉绿','哈苏影像 旗舰手机',0.2,6,6,'/images/sku/12.jpg'),(13,7,4299,'海信曲面电视 65英寸','4K 曲面屏',25,7,2,'/images/sku/13.jpg'),(14,7,5299,'海信曲面电视 75英寸','4K 曲面屏',32,7,2,'/images/sku/14.jpg'),(15,8,2899,'格力壁挂空调 1.5匹','变频 冷暖',12,8,4,'/images/sku/15.jpg'),(16,8,3899,'格力壁挂空调 2匹','变频 冷暖',16,8,4,'/images/sku/16.jpg'),(17,9,6299,'MateBook 14 i5 16G','2K触控屏 轻薄本',1.3,2,8,'/images/sku/17.jpg'),(18,9,7299,'MateBook 14 i7 16G','2K触控屏 轻薄本',1.3,2,8,'/images/sku/18.jpg'),(19,10,3999,'小米电视 75英寸 黑色','4K超高清 大屏',35,1,1,'/images/sku/19.jpg'),(20,10,4599,'小米电视 75英寸 Pro','4K超高清 大屏',36,1,1,'/images/sku/20.jpg');
/*!40000 ALTER TABLE `sku_info` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `sku_sale_attr_value`
--

DROP TABLE IF EXISTS `sku_sale_attr_value`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sku_sale_attr_value` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT 'id',
  `sku_id` bigint DEFAULT NULL COMMENT '库存单元id',
  `sale_attr_id` bigint DEFAULT NULL COMMENT '销售属性id（冗余)',
  `sale_attr_name` varchar(100) DEFAULT NULL COMMENT '销售属性名称(冗余)',
  `sale_attr_value_id` bigint DEFAULT NULL COMMENT '销售属性值id',
  `sale_attr_value_name` varchar(100) DEFAULT NULL COMMENT '销售属性值名称(冗余)',
  PRIMARY KEY (`id`),
  KEY `idx_sku_id` (`sku_id`),
  KEY `idx_sale_attr_id` (`sale_attr_id`),
  KEY `idx_sale_attr_value_id` (`sale_attr_value_id`)
) ENGINE=InnoDB AUTO_INCREMENT=42 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='SkuSaleAttrValue';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `sku_sale_attr_value`
--

LOCK TABLES `sku_sale_attr_value` WRITE;
/*!40000 ALTER TABLE `sku_sale_attr_value` DISABLE KEYS */;
INSERT INTO `sku_sale_attr_value` VALUES (1,1,1,'颜色',1,'黑色'),(2,1,3,'尺寸',3,'55英寸'),(3,2,1,'颜色',1,'黑色'),(4,2,3,'尺寸',4,'65英寸'),(5,3,1,'颜色',5,'雅丹黑'),(6,3,2,'版本',7,'256GB'),(7,4,1,'颜色',6,'白玉银'),(8,4,2,'版本',8,'512GB'),(9,5,4,'容量',9,'500L'),(10,5,1,'颜色',11,'银灰'),(11,6,4,'容量',10,'600L'),(12,6,1,'颜色',11,'银灰'),(13,7,5,'内存',12,'16GB'),(14,7,2,'版本',13,'RTX4060'),(15,8,5,'内存',12,'16GB'),(16,8,2,'版本',13,'RTX4060'),(17,9,4,'容量',14,'10kg'),(18,9,1,'颜色',16,'白色'),(19,10,4,'容量',15,'12kg'),(20,10,1,'颜色',16,'白色'),(21,11,1,'颜色',17,'星空黑'),(22,11,2,'版本',19,'标准版'),(23,12,1,'颜色',18,'飞泉绿'),(24,12,2,'版本',19,'标准版'),(25,13,3,'尺寸',20,'65英寸'),(26,13,1,'颜色',22,'黑色'),(27,14,3,'尺寸',21,'75英寸'),(28,14,1,'颜色',22,'黑色'),(29,15,1,'颜色',23,'白色'),(30,15,3,'尺寸',24,'1.5匹'),(31,16,1,'颜色',23,'白色'),(32,16,3,'尺寸',24,'1.5匹'),(33,17,5,'内存',25,'16GB'),(34,17,2,'版本',26,'i5'),(35,18,5,'内存',25,'16GB'),(36,18,2,'版本',26,'i7'),(37,19,3,'尺寸',27,'75英寸'),(38,19,1,'颜色',28,'黑色'),(39,20,3,'尺寸',27,'75英寸'),(40,20,1,'颜色',28,'黑色');
/*!40000 ALTER TABLE `sku_sale_attr_value` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `undo_log`
--

DROP TABLE IF EXISTS `undo_log`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `undo_log` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `branch_id` bigint NOT NULL COMMENT '分支事务id',
  `xid` varchar(100) NOT NULL COMMENT '全局事务id',
  `context` varchar(128) NOT NULL COMMENT '事务上下文',
  `rollback_info` longblob NOT NULL COMMENT '回滚信息（pojo.rollbackInfo: byte[]）',
  `log_status` int NOT NULL COMMENT '0-新建 1-已完成',
  `log_created` datetime NOT NULL COMMENT '创建时间',
  `log_modified` datetime NOT NULL COMMENT '修改时间',
  `ext` varchar(100) DEFAULT NULL COMMENT '扩展字段',
  PRIMARY KEY (`id`),
  UNIQUE KEY `ux_undo_log` (`xid`,`branch_id`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='UndoLog';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `undo_log`
--

LOCK TABLES `undo_log` WRITE;
/*!40000 ALTER TABLE `undo_log` DISABLE KEYS */;
INSERT INTO `undo_log` VALUES (1,1001,'192.168.1.10:8091:1234567890','undo_serialization',_binary '�&&RanchId\":1001}',1,'2026-12-08 10:00:00','2026-12-08 10:00:05',NULL),(2,1002,'192.168.1.10:8091:1234567891','undo_serialization',_binary '�&&RanchId\":1002}',1,'2026-12-08 10:12:00','2026-12-08 10:12:05',NULL),(3,1003,'192.168.1.10:8091:1234567892','undo_serialization',_binary '�&&RanchId\":1003}',0,'2026-12-08 13:10:00','2026-12-08 13:10:05',NULL),(4,1004,'192.168.1.10:8091:1234567893','undo_serialization',_binary '�&&RanchId\":1004}',1,'2026-12-07 09:45:00','2026-12-07 09:45:05',NULL);
/*!40000 ALTER TABLE `undo_log` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `ware_info`
--

DROP TABLE IF EXISTS `ware_info`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ware_info` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(200) DEFAULT NULL,
  `address` varchar(200) DEFAULT NULL,
  `areacode` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='WareInfo';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ware_info`
--

LOCK TABLES `ware_info` WRITE;
/*!40000 ALTER TABLE `ware_info` DISABLE KEYS */;
INSERT INTO `ware_info` VALUES (1,'北京中心仓','北京市海淀区','110000'),(2,'上海分仓','上海市浦东新区','310000'),(3,'广州分仓','广州市天河区','440000'),(4,'成都分仓','成都市高新区','510000');
/*!40000 ALTER TABLE `ware_info` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `ware_order_task`
--

DROP TABLE IF EXISTS `ware_order_task`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ware_order_task` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `order_sn` varchar(200) DEFAULT NULL,
  `order_id` bigint DEFAULT NULL COMMENT '订单编号',
  `consignee` varchar(200) DEFAULT NULL COMMENT '收货人',
  `consignee_tel` varchar(200) DEFAULT NULL COMMENT '收货人电话',
  `delivery_address` varchar(200) DEFAULT NULL COMMENT '送货地址',
  `order_comment` varchar(100) DEFAULT NULL COMMENT '订单备注',
  `payment_way` varchar(100) DEFAULT NULL COMMENT '付款方式 1:在线付款 2:货到付款',
  `task_status` varchar(100) DEFAULT NULL,
  `order_body` text COMMENT '订单描述',
  `tracking_no` varchar(200) DEFAULT NULL COMMENT '物流单号',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `ware_id` bigint DEFAULT NULL COMMENT '仓库编号',
  `task_comment` varchar(100) DEFAULT NULL COMMENT '工作单备注',
  PRIMARY KEY (`id`),
  KEY `idx_order_id` (`order_id`),
  KEY `idx_ware_id` (`ware_id`)
) ENGINE=InnoDB AUTO_INCREMENT=16 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='WareOrderTask';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ware_order_task`
--

LOCK TABLES `ware_order_task` WRITE;
/*!40000 ALTER TABLE `ware_order_task` DISABLE KEYS */;
INSERT INTO `ware_order_task` VALUES (1,'202612080001',1,'张三','13800138000','北京市朝阳区XX路1号','尽快发货','1','3','小米电视5 x1','SF1234567890','2026-12-08 10:00:00',1,'已出库'),(2,'202612080002',2,'李四','13900139000','上海市浦东新区YY路2号','工作日送达','1','4','华为Mate60 x1','JD9876543210','2026-12-08 10:12:00',2,'已签收'),(3,'202612080004',4,'赵六','13600136000','深圳市南山区科技园路8号','电话联系','1','1','海尔对开门冰箱 x1','','2026-12-08 13:10:00',2,'待拣货'),(4,'202612080005',5,'孙七','13500135000','杭州市西湖区文三路66号','注意轻放','2','4','美的滚筒洗衣机 x1','ZT5566778899','2026-12-07 09:45:00',4,'已签收'),(5,'202612080006',6,'周八','13400134000','北京市朝阳区建国路88号','分开包装','1','4','小米电视+格力空调','SF1112223334','2026-12-07 15:35:00',1,'已签收'),(6,'202612080008',8,'郑十','13200132000','武汉市江汉区解放大道33号','周末送达','2','3','华为MateBook 14 x1','JD4455667788','2026-12-06 10:05:00',4,'已出库'),(7,'202612080009',9,'郑十二','13100131000','南京市鼓楼区中山北路12号','尽快发货','1','2','小米电视 75英寸 x1','','2026-12-08 14:25:00',1,'拣货中'),(8,'202612080010',10,'李十三','13000130000','上海市静安区南京西路99号','贵重物品','1','4','拯救者Y9000P x1','SF9988776655','2026-12-05 11:35:00',3,'已签收');
/*!40000 ALTER TABLE `ware_order_task` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `ware_order_task_detail`
--

DROP TABLE IF EXISTS `ware_order_task_detail`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ware_order_task_detail` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `sku_id` bigint DEFAULT NULL COMMENT 'sku_id',
  `sku_name` varchar(200) DEFAULT NULL COMMENT 'sku名称',
  `sku_nums` int DEFAULT NULL COMMENT '购买个数',
  `task_id` bigint DEFAULT NULL COMMENT '工作单编号',
  `ware_id` bigint DEFAULT NULL COMMENT '仓库id',
  `lock_status` int DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_sku_id` (`sku_id`),
  KEY `idx_task_id` (`task_id`),
  KEY `idx_ware_id` (`ware_id`)
) ENGINE=InnoDB AUTO_INCREMENT=15 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='WareOrderTaskDetail';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ware_order_task_detail`
--

LOCK TABLES `ware_order_task_detail` WRITE;
/*!40000 ALTER TABLE `ware_order_task_detail` DISABLE KEYS */;
INSERT INTO `ware_order_task_detail` VALUES (1,1,'小米电视5 55英寸 黑色',1,1,1,0),(2,3,'华为Mate60 雅丹黑 256GB',1,2,2,0),(3,5,'海尔对开门冰箱 501L 银灰',1,3,2,1),(4,9,'美的滚筒洗衣机 10kg 白色',1,4,4,0),(5,19,'小米电视 75英寸 黑色',1,5,1,0),(6,15,'格力壁挂空调 1.5匹',1,5,1,0),(7,17,'MateBook 14 i5 16G',1,6,4,0),(8,19,'小米电视 75英寸 黑色',1,7,1,1),(9,8,'拯救者Y9000P i9 16G 1T',1,8,3,0);
/*!40000 ALTER TABLE `ware_order_task_detail` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `ware_sku`
--

DROP TABLE IF EXISTS `ware_sku`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ware_sku` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '编号',
  `sku_id` bigint DEFAULT NULL COMMENT 'skuid',
  `warehouse_id` bigint DEFAULT NULL COMMENT '仓库id',
  `stock` int DEFAULT NULL COMMENT '库存数',
  `stock_name` varchar(100) DEFAULT NULL COMMENT '存货名称',
  `stock_locked` int DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_sku_id` (`sku_id`),
  KEY `idx_warehouse_id` (`warehouse_id`)
) ENGINE=InnoDB AUTO_INCREMENT=17 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='WareSku';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ware_sku`
--

LOCK TABLES `ware_sku` WRITE;
/*!40000 ALTER TABLE `ware_sku` DISABLE KEYS */;
INSERT INTO `ware_sku` VALUES (1,1,1,100,'小米电视5 55英寸 黑色',5),(2,2,1,60,'小米电视5 65英寸 黑色',2),(3,3,2,80,'华为Mate60 雅丹黑 256GB',10),(4,4,2,45,'华为Mate60 白玉银 512GB',3),(5,5,1,30,'海尔对开门冰箱 501L 银灰',4),(6,6,3,25,'海尔对开门冰箱 601L 白色',0),(7,7,2,50,'拯救者Y9000P i7 16G 512G',8),(8,8,2,20,'拯救者Y9000P i9 16G 1T',2),(9,9,4,70,'美的滚筒洗衣机 10kg 白色',6),(10,10,4,40,'美的滚筒洗衣机 12kg 银色',1),(11,11,1,90,'OPPO Find X6 星空黑',12),(12,12,1,85,'OPPO Find X6 飞泉绿',7),(13,13,3,35,'海信曲面电视 65英寸',3),(14,14,3,28,'海信曲面电视 75英寸',0),(15,15,4,120,'格力壁挂空调 1.5匹',15),(16,16,4,60,'格力壁挂空调 2匹',4);
/*!40000 ALTER TABLE `ware_sku` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-21 17:16:38
