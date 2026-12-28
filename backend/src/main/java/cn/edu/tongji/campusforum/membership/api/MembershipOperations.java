package cn.edu.tongji.campusforum.membership.api;

import cn.edu.tongji.campusforum.common.ActionReason;
import cn.edu.tongji.campusforum.common.AdminQuery;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.util.MultiValueMap;
import tools.jackson.databind.JsonNode;

/** Administrator operations participate in the governance transaction and its audit. */
public interface MembershipOperations {
    PlanList plans(long actorId);
    Plan createPlan(long actorId, PlanInput input);
    Plan updatePlan(long actorId, long planId, PlanInput input);
    boolean deletePlan(long actorId, long planId);
    OrderPage orders(long actorId, OrderQuery query);

    record Plan(long id, String name, long priceFen, String currency, int durationDays, boolean enabled) {}
    record PlanList(List<Plan> items) {}
    record PlanSnapshot(long planId, String name, long priceFen, String currency, int durationDays) {}
    record AdminOrder(String id, long buyerId, String buyerDisplayName, String channel, PlanSnapshot plan,
            String paymentStatus, String grantStatus, Instant createdAt, Instant expiresAt, Instant paidAt,
            Instant grantedAt, Instant grantedUntil) {}
    record OrderPage(List<AdminOrder> items, long page, int size, long total) {}

    record PlanDelete(String reason) {
        public void validate() { ActionReason.validate(reason); }
    }

    record PlanInput(String name, long priceFen, String currency, int durationDays, boolean enabled, String reason) {
        @JsonCreator
        public static PlanInput read(@JsonProperty("name") JsonNode name,
                @JsonProperty("priceFen") JsonNode price, @JsonProperty("currency") JsonNode currency,
                @JsonProperty("durationDays") JsonNode days, @JsonProperty("enabled") JsonNode enabled,
                @JsonProperty("reason") JsonNode reason) {
            if (name == null || !name.isString() || currency == null || !currency.isString()
                    || reason == null || !reason.isString() || enabled == null || !enabled.isBoolean())
                throw AdminQuery.invalid();
            var input = new PlanInput(name.stringValue().strip(), integer(price, 100_000_000),
                    currency.stringValue(), (int) integer(days, 3650), enabled.booleanValue(), reason.stringValue());
            input.validate();
            return input;
        }
        private static long integer(JsonNode value, long max) {
            if (value == null || !value.isIntegralNumber() || !value.canConvertToLong()
                    || value.longValue() < 1 || value.longValue() > max) throw AdminQuery.invalid();
            return value.longValue();
        }
        public void validate() {
            ActionReason.validate(reason);
            if (name == null || name.codePointCount(0, name.length()) > 60
                    || name.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c) || c == 0xFEFF)
                    || !"CNY".equals(currency) || priceFen < 1 || priceFen > 100_000_000
                    || durationDays < 1 || durationDays > 3650) throw AdminQuery.invalid();
        }
    }

    record OrderQuery(long page, int size, Long buyerId, String orderId) {
        public static OrderQuery parse(MultiValueMap<String, String> params) {
            if (!Set.of("page", "size", "buyerId", "orderId").containsAll(params.keySet())) throw AdminQuery.invalid();
            String buyer = one(params, "buyerId"), order = one(params, "orderId");
            if (order != null && !order.matches("[a-f0-9]{32}")) throw AdminQuery.invalid();
            return new OrderQuery(number(one(params, "page"), 1, 9007199254740991L),
                    (int) number(one(params, "size"), 20, 100),
                    buyer == null ? null : number(buyer, 1, 9007199254740991L), order);
        }
        private static String one(MultiValueMap<String, String> params, String key) {
            var values = params.get(key);
            if (values == null) return null;
            if (values.size() != 1 || values.getFirst() == null) throw AdminQuery.invalid();
            return values.getFirst();
        }
        private static long number(String value, long fallback, long max) {
            if (value == null) return fallback;
            if (!value.matches("[0-9]+")) throw AdminQuery.invalid();
            try {
                long result = Long.parseLong(value);
                if (result < 1 || result > max) throw AdminQuery.invalid();
                return result;
            } catch (NumberFormatException failure) { throw AdminQuery.invalid(); }
        }
        public long offset() { return (page - 1) * size; }
    }
}
