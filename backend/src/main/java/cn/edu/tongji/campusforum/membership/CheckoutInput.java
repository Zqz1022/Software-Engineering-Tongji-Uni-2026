package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.common.BusinessException;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.JsonNode;

record CheckoutInput(CheckoutClientType clientType) {
    @JsonCreator
    static CheckoutInput read(@JsonProperty("clientType") JsonNode value) {
        if (value != null && value.isString()) {
            for (var type : CheckoutClientType.values()) {
                if (type.name().equals(value.stringValue())) return new CheckoutInput(type);
            }
        }
        throw new BusinessException(400, "INVALID_REQUEST", "支付客户端类型不正确");
    }
}
