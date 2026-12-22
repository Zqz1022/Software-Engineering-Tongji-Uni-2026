package cn.edu.tongji.campusforum.membership;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

record OrderInput(long planId, PaymentChannel channel, String clientRequestId) {
    @JsonCreator
    static OrderInput read(@JsonProperty("planId") JsonNode planId,
            @JsonProperty("channel") String channel, @JsonProperty("clientRequestId") String clientRequestId) {
        // Binding directly to long would silently truncate a fractional JSON number.
        if (planId == null || !planId.isIntegralNumber() || !planId.canConvertToLong()
                || planId.longValue() < 1 || planId.longValue() > 9007199254740991L
                || channel == null || clientRequestId == null) {
            throw new IllegalArgumentException("Invalid order input");
        }
        String key = UUID.fromString(clientRequestId).toString();
        if (!key.equalsIgnoreCase(clientRequestId)) {
            throw new IllegalArgumentException("Expected a canonical UUID");
        }
        return new OrderInput(planId.longValue(), PaymentChannel.valueOf(channel), key);
    }
}
