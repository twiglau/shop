-- ============================================================
-- shop 商城建表脚本
-- 依据：docs/mysql/table.png 表名 + common/pojo 实体字段
-- 字段类型由 Java 类型映射；驼峰字段名转下划线命名
-- MySQL 8.x / charset utf8mb4 / 引擎 InnoDB
-- ============================================================

DROP DATABASE IF EXISTS shop;
CREATE DATABASE shop DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE shop;

-- BaseAttrInfo
CREATE TABLE IF NOT EXISTS `base_attr_info` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `attr_name` VARCHAR(100) COMMENT '属性名称',
  `catalog3_id` BIGINT,
  `is_enabled` VARCHAR(100) DEFAULT '1' COMMENT '启用：1 停用：0',
  PRIMARY KEY (`id`),
  KEY `idx_catalog3_id` (`catalog3_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='BaseAttrInfo';

-- BaseAttrValue
CREATE TABLE IF NOT EXISTS `base_attr_value` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `value_name` VARCHAR(100) COMMENT '属性值名称',
  `attr_id` BIGINT COMMENT '属性id',
  `is_enabled` VARCHAR(100) DEFAULT '1' COMMENT '启用：1 停用：0 1',
  PRIMARY KEY (`id`),
  KEY `idx_attr_id` (`attr_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='BaseAttrValue';

-- BaseCatalog1
CREATE TABLE IF NOT EXISTS `base_catalog1` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `name` VARCHAR(200) COMMENT '分类名称',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='BaseCatalog1';

-- BaseCatalog2
CREATE TABLE IF NOT EXISTS `base_catalog2` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `name` VARCHAR(200) COMMENT '二级分类名称',
  `catalog1_id` INT COMMENT '一级分类编号',
  PRIMARY KEY (`id`),
  KEY `idx_catalog1_id` (`catalog1_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='BaseCatalog2';

-- BaseCatalog3
CREATE TABLE IF NOT EXISTS `base_catalog3` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `name` VARCHAR(200) COMMENT '三级分类名称',
  `catalog2_id` BIGINT COMMENT '二级分类编号',
  PRIMARY KEY (`id`),
  KEY `idx_catalog2_id` (`catalog2_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='BaseCatalog3';

-- BaseSaleAttr
CREATE TABLE IF NOT EXISTS `base_sale_attr` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `name` VARCHAR(200) COMMENT '销售属性名称',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='BaseSaleAttr';

-- Brand
CREATE TABLE IF NOT EXISTS `brand` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `name` VARCHAR(200),
  `first_letter` VARCHAR(200) COMMENT '首字母',
  `sort` INT,
  `factory_status` INT COMMENT '是否为品牌制造商：0->不是；1->是',
  `show_status` INT,
  `product_count` INT COMMENT '产品数量',
  `product_comment_count` INT COMMENT '产品评论数量',
  `logo` VARCHAR(200) COMMENT '品牌logo',
  `big_pic` VARCHAR(200) COMMENT '专区大图',
  `brand_story` TEXT COMMENT '品牌故事',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Brand';

-- CartItem
CREATE TABLE IF NOT EXISTS `cart_item` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `product_id` BIGINT,
  `product_sku_id` BIGINT,
  `member_id` BIGINT,
  `quantity` INT COMMENT '购买数量',
  `price` DECIMAL(10,2) COMMENT '添加到购物车的价格',
  `sp1` VARCHAR(100) COMMENT '销售属性1',
  `sp2` VARCHAR(100) COMMENT '销售属性2',
  `sp3` VARCHAR(100) COMMENT '销售属性3',
  `product_pic` VARCHAR(200) COMMENT '商品主图',
  `product_name` VARCHAR(200) COMMENT '商品名称',
  `product_sub_title` VARCHAR(200) COMMENT '商品副标题（卖点）',
  `product_sku_code` VARCHAR(200) COMMENT '商品sku条码',
  `member_nickname` VARCHAR(100) COMMENT '会员昵称',
  `create_date` DATETIME COMMENT '创建时间',
  `modify_date` DATETIME COMMENT '修改时间',
  `delete_status` INT COMMENT '是否删除',
  `product_category_id` BIGINT COMMENT '商品分类',
  `product_brand` VARCHAR(100),
  `product_sn` VARCHAR(100),
  `product_attr` TEXT COMMENT '商品销售属性:[{"key":"颜色","value":"颜色"},{"key":"容量","value":"4G"}]',
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`),
  KEY `idx_product_sku_id` (`product_sku_id`),
  KEY `idx_member_id` (`member_id`),
  KEY `idx_product_category_id` (`product_category_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='CartItem';

-- Comment
CREATE TABLE IF NOT EXISTS `comment` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `product_id` BIGINT,
  `member_nick_name` VARCHAR(200),
  `product_name` VARCHAR(200),
  `star` INT COMMENT '评价星数：0->5',
  `member_ip` VARCHAR(100) COMMENT '评价的ip',
  `create_time` DATETIME,
  `show_status` INT,
  `product_attribute` TEXT COMMENT '购买时的商品属性',
  `collect_couont` INT,
  `read_count` INT,
  `content` TEXT,
  `pics` TEXT COMMENT '上传图片地址，以逗号隔开',
  `member_icon` VARCHAR(100) COMMENT '评论用户头像',
  `replay_count` INT,
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Comment';

-- CommentReplay
CREATE TABLE IF NOT EXISTS `comment_replay` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `comment_id` BIGINT,
  `member_nick_name` VARCHAR(200),
  `member_icon` VARCHAR(100),
  `content` TEXT,
  `create_time` DATETIME,
  `type` INT COMMENT '评论人员类型；0->会员；1->管理员',
  PRIMARY KEY (`id`),
  KEY `idx_comment_id` (`comment_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='CommentReplay';

-- CompanyAddress
CREATE TABLE IF NOT EXISTS `company_address` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `address_name` VARCHAR(100) COMMENT '地址名称',
  `send_status` INT COMMENT '默认发货地址：0->否；1->是',
  `receive_status` INT COMMENT '是否默认收货地址：0->否；1->是',
  `name` VARCHAR(200) COMMENT '收发货人姓名',
  `phone` VARCHAR(200) COMMENT '收货人电话',
  `province` VARCHAR(200) COMMENT '省/直辖市',
  `city` VARCHAR(200) COMMENT '市',
  `region` VARCHAR(200) COMMENT '区',
  `detail_address` TEXT COMMENT '详细地址',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='CompanyAddress';

-- Member
CREATE TABLE IF NOT EXISTS `member` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `member_level_id` BIGINT,
  `username` VARCHAR(200) COMMENT '用户名',
  `password` VARCHAR(100) COMMENT '密码',
  `nickname` VARCHAR(200) COMMENT '昵称',
  `phone` VARCHAR(200) COMMENT '手机号码',
  `status` INT COMMENT '帐号启用状态:0->禁用；1->启用',
  `create_time` DATETIME COMMENT '注册时间',
  `icon` VARCHAR(100) COMMENT '头像',
  `gender` INT COMMENT '性别：0->未知；1->男；2->女',
  `birthday` DATETIME COMMENT '生日',
  `city` VARCHAR(200) COMMENT '所做城市',
  `job` VARCHAR(100) COMMENT '职业',
  `personalized_signature` VARCHAR(100) COMMENT '个性签名',
  `source_type` INT COMMENT '用户来源',
  `integration` INT COMMENT '积分',
  `growth` INT COMMENT '成长值',
  `luckey_count` INT COMMENT '剩余抽奖次数',
  `history_integration` INT COMMENT '历史积分数量',
  PRIMARY KEY (`id`),
  KEY `idx_member_level_id` (`member_level_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Member';

-- MemberLevel
CREATE TABLE IF NOT EXISTS `member_level` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `name` VARCHAR(200),
  `growth_point` INT,
  `default_status` INT COMMENT '是否为默认等级：0->不是；1->是',
  `free_freight_point` DECIMAL(10,2) COMMENT '免运费标准',
  `comment_growth_point` INT COMMENT '每次评价获取的成长值',
  `priviledge_free_freight` INT COMMENT '是否有免邮特权',
  `priviledge_sign_in` INT COMMENT '是否有签到特权',
  `priviledge_comment` INT COMMENT '是否有评论获奖励特权',
  `priviledge_promotion` INT COMMENT '是否有专享活动特权',
  `priviledge_member_price` INT COMMENT '是否有会员价格特权',
  `priviledge_birthday` INT COMMENT '是否有生日特权',
  `note` TEXT,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MemberLevel';

-- MemberReceiveAddress
CREATE TABLE IF NOT EXISTS `member_receive_address` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `member_id` BIGINT,
  `name` VARCHAR(200) COMMENT '收货人名称',
  `phone_number` VARCHAR(200),
  `default_status` INT COMMENT '是否为默认',
  `post_code` VARCHAR(100) COMMENT '邮政编码',
  `province` VARCHAR(200) COMMENT '省份/直辖市',
  `city` VARCHAR(200) COMMENT '城市',
  `region` VARCHAR(200) COMMENT '区',
  `detail_address` TEXT COMMENT '详细地址(街道)',
  PRIMARY KEY (`id`),
  KEY `idx_member_id` (`member_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MemberReceiveAddress';

-- Order
CREATE TABLE IF NOT EXISTS `order` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '订单id',
  `member_id` BIGINT,
  `coupon_id` BIGINT,
  `order_sn` VARCHAR(200) COMMENT '订单编号',
  `create_time` DATETIME COMMENT '提交时间',
  `member_username` VARCHAR(100) COMMENT '用户帐号',
  `total_amount` DECIMAL(10,2) COMMENT '订单总金额',
  `pay_amount` DECIMAL(10,2) COMMENT '应付金额（实际支付金额）',
  `freight_amount` DECIMAL(10,2) COMMENT '运费金额',
  `promotion_amount` DECIMAL(10,2) COMMENT '促销优化金额（促销价、满减、阶梯价）',
  `integration_amount` DECIMAL(10,2) COMMENT '积分抵扣金额',
  `coupon_amount` DECIMAL(10,2) COMMENT '优惠券抵扣金额',
  `discount_amount` DECIMAL(10,2) COMMENT '管理员后台调整订单使用的折扣金额',
  `pay_type` INT COMMENT '支付方式：0->未支付；1->支付宝；2->微信',
  `source_type` INT COMMENT '订单来源：0->PC订单；1->app订单',
  `status` INT COMMENT '订单状态：0->待付款；1->待发货；2->已发货；3->已完成；4->已关闭；5->无效订单',
  `order_type` INT COMMENT '订单类型：0->正常订单；1->秒杀订单',
  `delivery_company` VARCHAR(100) COMMENT '物流公司(配送方式)',
  `delivery_sn` VARCHAR(200) COMMENT '物流单号',
  `auto_confirm_day` INT COMMENT '自动确认时间（天）',
  `integration` INT COMMENT '可以获得的积分',
  `growth` INT COMMENT '可以活动的成长值',
  `promotion_info` TEXT COMMENT '活动信息',
  `bill_type` INT COMMENT '发票类型：0->不开发票；1->电子发票；2->纸质发票',
  `bill_header` VARCHAR(100) COMMENT '发票抬头',
  `bill_content` VARCHAR(100) COMMENT '发票内容',
  `bill_receiver_phone` VARCHAR(100) COMMENT '收票人电话',
  `bill_receiver_email` VARCHAR(100) COMMENT '收票人邮箱',
  `receiver_name` VARCHAR(200) COMMENT '收货人姓名',
  `receiver_phone` VARCHAR(200) COMMENT '收货人电话',
  `receiver_post_code` VARCHAR(100) COMMENT '收货人邮编',
  `receiver_province` VARCHAR(200) COMMENT '省份/直辖市',
  `receiver_city` VARCHAR(200) COMMENT '城市',
  `receiver_region` VARCHAR(200) COMMENT '区',
  `receiver_detail_address` VARCHAR(200) COMMENT '详细地址',
  `note` TEXT COMMENT '订单备注',
  `confirm_status` INT COMMENT '确认收货状态：0->未确认；1->已确认',
  `delete_status` INT COMMENT '删除状态：0->未删除；1->已删除',
  `use_integration` INT COMMENT '下单时使用的积分',
  `payment_time` DATETIME COMMENT '支付时间',
  `delivery_time` DATETIME COMMENT '发货时间',
  `receive_time` DATETIME COMMENT '确认收货时间',
  `comment_time` DATETIME COMMENT '评价时间',
  `modify_time` DATETIME COMMENT '修改时间',
  PRIMARY KEY (`id`),
  KEY `idx_member_id` (`member_id`),
  KEY `idx_coupon_id` (`coupon_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Order';

-- OrderDetail
CREATE TABLE IF NOT EXISTS `order_detail` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `order_id` BIGINT COMMENT '订单id',
  `order_sn` VARCHAR(200) COMMENT '订单编号',
  `product_id` BIGINT,
  `product_pic` VARCHAR(200),
  `product_name` VARCHAR(200),
  `product_brand` VARCHAR(100),
  `product_sn` VARCHAR(100),
  `product_price` DECIMAL(10,2) COMMENT '销售价格',
  `product_quantity` INT COMMENT '购买数量',
  `product_sku_id` BIGINT COMMENT '商品sku编号',
  `product_sku_code` VARCHAR(200) COMMENT '商品sku条码',
  `product_category_id` BIGINT COMMENT '商品分类id',
  `sp1` VARCHAR(100) COMMENT '商品的销售属性',
  `sp2` VARCHAR(100),
  `sp3` VARCHAR(100),
  `promotion_name` VARCHAR(100) COMMENT '商品促销名称',
  `promotion_amount` DECIMAL(10,2) COMMENT '商品促销分解金额',
  `coupon_amount` DECIMAL(10,2) COMMENT '优惠券优惠分解金额',
  `integration_amount` DECIMAL(10,2) COMMENT '积分优惠分解金额',
  `real_amount` DECIMAL(10,2) COMMENT '该商品经过优惠后的分解金额',
  `gift_integration` INT,
  `gift_growth` INT,
  `product_attr` TEXT COMMENT '商品销售属性:[{"key":"颜色","value":"颜色"},{"key":"容量","value":"4G"}]',
  PRIMARY KEY (`id`),
  KEY `idx_order_id` (`order_id`),
  KEY `idx_product_id` (`product_id`),
  KEY `idx_product_sku_id` (`product_sku_id`),
  KEY `idx_product_category_id` (`product_category_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='OrderDetail';

-- PaymentInfo
CREATE TABLE IF NOT EXISTS `payment_info` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `order_sn` VARCHAR(200) COMMENT '对外业务编号',
  `order_id` VARCHAR(100) COMMENT '订单编号',
  `alipay_trade_no` VARCHAR(100) COMMENT '支付宝交易编号',
  `total_amount` DECIMAL(10,2) COMMENT '支付金额',
  `subject` VARCHAR(100) COMMENT '交易内容',
  `payment_status` VARCHAR(100) COMMENT '支付状态',
  `create_time` DATETIME COMMENT '创建时间',
  `confirm_time` DATETIME COMMENT '创建时间',
  `callback_content` TEXT COMMENT '回调信息',
  `callback_time` DATETIME,
  PRIMARY KEY (`id`),
  KEY `idx_order_id` (`order_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='PaymentInfo';

-- ProductImage
CREATE TABLE IF NOT EXISTS `product_image` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `product_id` BIGINT COMMENT '商品id',
  `img_name` VARCHAR(200) COMMENT '图片名称',
  `img_url` VARCHAR(200) COMMENT '图片路径',
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='ProductImage';

-- ProductInfo
CREATE TABLE IF NOT EXISTS `product_info` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '商品id',
  `product_name` VARCHAR(200),
  `description` VARCHAR(100) COMMENT '商品描述(后台简述）',
  `catalog3_id` BIGINT COMMENT '三级分类id',
  `tm_id` BIGINT COMMENT '品牌id',
  PRIMARY KEY (`id`),
  KEY `idx_catalog3_id` (`catalog3_id`),
  KEY `idx_tm_id` (`tm_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='ProductInfo';

-- ProductSaleAttr
CREATE TABLE IF NOT EXISTS `product_sale_attr` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT 'id',
  `product_id` BIGINT COMMENT '商品id',
  `sale_attr_id` BIGINT COMMENT '销售属性id',
  `sale_attr_name` VARCHAR(100) COMMENT '销售属性名称(冗余)',
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`),
  KEY `idx_sale_attr_id` (`sale_attr_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='ProductSaleAttr';

-- ProductSaleAttrValue
CREATE TABLE IF NOT EXISTS `product_sale_attr_value` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT 'id',
  `product_id` BIGINT COMMENT '商品id',
  `sale_attr_id` BIGINT COMMENT '销售属性id',
  `sale_attr_value_name` VARCHAR(100) COMMENT '销售属性值名称',
  `is_checked` INT COMMENT '存储sku的选中状态，1代表被选中，0代表不被选中',
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`),
  KEY `idx_sale_attr_id` (`sale_attr_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='ProductSaleAttrValue';

-- ProductVertifyRecord
CREATE TABLE IF NOT EXISTS `product_verify_record` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `product_id` BIGINT,
  `create_time` DATETIME,
  `vertify_man` VARCHAR(100) COMMENT '审核人',
  `status` INT,
  `detail` TEXT COMMENT '反馈详情',
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='ProductVertifyRecord';

-- SkuAttrValue
CREATE TABLE IF NOT EXISTS `sku_attr_value` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `attr_id` BIGINT COMMENT '属性id（冗余)',
  `value_id` BIGINT COMMENT '属性值id',
  `sku_id` BIGINT COMMENT 'skuid',
  PRIMARY KEY (`id`),
  KEY `idx_attr_id` (`attr_id`),
  KEY `idx_value_id` (`value_id`),
  KEY `idx_sku_id` (`sku_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='SkuAttrValue';

-- SkuImage
CREATE TABLE IF NOT EXISTS `sku_image` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `sku_id` BIGINT COMMENT '商品id',
  `img_name` VARCHAR(200) COMMENT '图片名称（冗余）',
  `img_url` VARCHAR(200) COMMENT '图片路径(冗余)',
  `product_img_id` BIGINT,
  `is_default` VARCHAR(100) COMMENT '是否默认',
  PRIMARY KEY (`id`),
  KEY `idx_sku_id` (`sku_id`),
  KEY `idx_product_img_id` (`product_img_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='SkuImage';

-- SkuInfo
CREATE TABLE IF NOT EXISTS `sku_info` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '库存id(itemID)',
  `product_id` BIGINT,
  `price` DOUBLE COMMENT '价格',
  `sku_name` VARCHAR(200) COMMENT 'sku名称',
  `sku_desc` VARCHAR(200) COMMENT '商品规格描述',
  `weight` DOUBLE,
  `tm_id` BIGINT COMMENT '品牌(冗余)',
  `catalog3_id` BIGINT COMMENT '三级分类id（冗余)',
  `sku_default_img` VARCHAR(200) COMMENT '默认显示图片(冗余)',
  PRIMARY KEY (`id`),
  KEY `idx_product_id` (`product_id`),
  KEY `idx_tm_id` (`tm_id`),
  KEY `idx_catalog3_id` (`catalog3_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='SkuInfo';

-- SkuSaleAttrValue
CREATE TABLE IF NOT EXISTS `sku_sale_attr_value` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT 'id',
  `sku_id` BIGINT COMMENT '库存单元id',
  `sale_attr_id` BIGINT COMMENT '销售属性id（冗余)',
  `sale_attr_name` VARCHAR(100) COMMENT '销售属性名称(冗余)',
  `sale_attr_value_id` BIGINT COMMENT '销售属性值id',
  `sale_attr_value_name` VARCHAR(100) COMMENT '销售属性值名称(冗余)',
  PRIMARY KEY (`id`),
  KEY `idx_sku_id` (`sku_id`),
  KEY `idx_sale_attr_id` (`sale_attr_id`),
  KEY `idx_sale_attr_value_id` (`sale_attr_value_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='SkuSaleAttrValue';

-- WareInfo
CREATE TABLE IF NOT EXISTS `ware_info` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `name` VARCHAR(200),
  `address` VARCHAR(200),
  `areacode` VARCHAR(100),
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='WareInfo';

-- WareOrderTask
CREATE TABLE IF NOT EXISTS `ware_order_task` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `order_sn` VARCHAR(200),
  `order_id` BIGINT COMMENT '订单编号',
  `consignee` VARCHAR(200) COMMENT '收货人',
  `consignee_tel` VARCHAR(200) COMMENT '收货人电话',
  `delivery_address` VARCHAR(200) COMMENT '送货地址',
  `order_comment` VARCHAR(100) COMMENT '订单备注',
  `payment_way` VARCHAR(100) COMMENT '付款方式 1:在线付款 2:货到付款',
  `task_status` VARCHAR(100),
  `order_body` TEXT COMMENT '订单描述',
  `tracking_no` VARCHAR(200) COMMENT '物流单号',
  `create_time` DATETIME COMMENT '创建时间',
  `ware_id` BIGINT COMMENT '仓库编号',
  `task_comment` VARCHAR(100) COMMENT '工作单备注',
  PRIMARY KEY (`id`),
  KEY `idx_order_id` (`order_id`),
  KEY `idx_ware_id` (`ware_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='WareOrderTask';

-- WareOrderTaskDetail
CREATE TABLE IF NOT EXISTS `ware_order_task_detail` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `sku_id` BIGINT COMMENT 'sku_id',
  `sku_name` VARCHAR(200) COMMENT 'sku名称',
  `sku_nums` INT COMMENT '购买个数',
  `task_id` BIGINT COMMENT '工作单编号',
  `ware_id` BIGINT COMMENT '仓库id',
  `lock_status` INT,
  PRIMARY KEY (`id`),
  KEY `idx_sku_id` (`sku_id`),
  KEY `idx_task_id` (`task_id`),
  KEY `idx_ware_id` (`ware_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='WareOrderTaskDetail';

-- WareSku
CREATE TABLE IF NOT EXISTS `ware_sku` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `sku_id` BIGINT COMMENT 'skuid',
  `warehouse_id` BIGINT COMMENT '仓库id',
  `stock` INT COMMENT '库存数',
  `stock_name` VARCHAR(100) COMMENT '存货名称',
  `stock_locked` INT,
  PRIMARY KEY (`id`),
  KEY `idx_sku_id` (`sku_id`),
  KEY `idx_warehouse_id` (`warehouse_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='WareSku';

-- 补充：pojo 中存在但 table.png 未列出的两张表

-- ShopMessage（可靠消息表）
-- 注意：pojo 字段名 messagaeId 为原有拼写（messagae），列名保持 messagae_id 以匹配 MyBatis 驼峰映射
CREATE TABLE IF NOT EXISTS `shop_message` (
  `messagae_id` INT NOT NULL AUTO_INCREMENT COMMENT '消息id（对应 pojo.messagaeId，原拼写）',
  `message_content` TEXT COMMENT '存储json格式',
  `exchange_name` VARCHAR(100) COMMENT '交换机名',
  `message_routing_key` VARCHAR(100) COMMENT '消息路由键',
  `exchange_routing_key` VARCHAR(100) COMMENT '交换机路由键',
  `message_status` INT COMMENT '0-新建 1-已发送 3-已抵达 4-已消费',
  `create_time` DATETIME COMMENT '创建时间',
  `update_time` DATETIME COMMENT '更新时间',
  PRIMARY KEY (`messagae_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='ShopMessage';

-- UndoLog（Seata 分布式事务回滚日志表）
-- rollbackInfo 为 byte[] 映射为 LONGBLOB；约束按 Seata 官方 undo_log 表补充
CREATE TABLE IF NOT EXISTS `undo_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '编号',
  `branch_id` BIGINT NOT NULL COMMENT '分支事务id',
  `xid` VARCHAR(100) NOT NULL COMMENT '全局事务id',
  `context` VARCHAR(128) NOT NULL COMMENT '事务上下文',
  `rollback_info` LONGBLOB NOT NULL COMMENT '回滚信息（pojo.rollbackInfo: byte[]）',
  `log_status` INT NOT NULL COMMENT '0-新建 1-已完成',
  `log_created` DATETIME NOT NULL COMMENT '创建时间',
  `log_modified` DATETIME NOT NULL COMMENT '修改时间',
  `ext` VARCHAR(100) DEFAULT NULL COMMENT '扩展字段',
  PRIMARY KEY (`id`),
  UNIQUE KEY `ux_undo_log` (`xid`, `branch_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='UndoLog';
