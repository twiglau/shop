package org.twiglau.shop.common.pojo;


import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.io.Serializable;
import java.util.Date;

/**
 * ShopMessage
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class ShopMessage implements Serializable {
    private static final long serialVersionUID = 1L;

    /**
     * 消息id（对应 pojo.messagaeId，原拼写）
     */
    private Integer messagaeId;

    /**
     * 存储json格式
     */
    private String messageContent;

    /**
     * 交换机名
     */
    private String exchangeName;

    /**
     * 消息路由键
     */
    private String messageRoutingKey;

    /**
     * 交换机路由键
     */
    private String exchangeRoutingKey;

    /**
     * 0-新建 1-已发送 3-已抵达 4-已消费
     */
    private Integer messageStatus;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    public Integer getMessagaeId() {
        return messagaeId;
    }

    public void setMessagaeId(Integer messagaeId) {
        this.messagaeId = messagaeId;
    }

    public String getMessageContent() {
        return messageContent;
    }

    public void setMessageContent(String messageContent) {
        this.messageContent = messageContent;
    }

    public String getExchangeName() {
        return exchangeName;
    }

    public void setExchangeName(String exchangeName) {
        this.exchangeName = exchangeName;
    }

    public String getMessageRoutingKey() {
        return messageRoutingKey;
    }

    public void setMessageRoutingKey(String messageRoutingKey) {
        this.messageRoutingKey = messageRoutingKey;
    }

    public String getExchangeRoutingKey() {
        return exchangeRoutingKey;
    }

    public void setExchangeRoutingKey(String exchangeRoutingKey) {
        this.exchangeRoutingKey = exchangeRoutingKey;
    }

    public Integer getMessageStatus() {
        return messageStatus;
    }

    public void setMessageStatus(Integer messageStatus) {
        this.messageStatus = messageStatus;
    }

    public Date getCreateTime() {
        return createTime;
    }

    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }

    public Date getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(Date updateTime) {
        this.updateTime = updateTime;
    }
}