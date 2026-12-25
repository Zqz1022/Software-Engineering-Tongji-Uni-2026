package cn.edu.tongji.campusforum.membership.api;

import cn.edu.tongji.campusforum.common.ActionReason;
import cn.edu.tongji.campusforum.common.AdminQuery;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonCreator;
import java.time.OffsetDateTime;
import java.time.DateTimeException;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

/** Writes participate in the caller's transaction, including its governance audit. */
public interface MembershipAdministration {
    ExpiryChange adjustExpiry(long actorId, long userId, ExpiryUpdate input);

    record ExpiryChange(Instant previousExpiresAt, Instant newExpiresAt, MembershipView membership,
            boolean changed) {}

    record ExpiryUpdate(
            @JsonProperty(required = true) @JsonFormat(shape = JsonFormat.Shape.STRING) Instant expectedExpiresAt,
            @JsonProperty(required = true) @JsonFormat(shape = JsonFormat.Shape.STRING) Instant expiresAt,
            String reason) {
        @JsonCreator
        public static ExpiryUpdate fromJson(@JsonProperty(value = "expectedExpiresAt", required = true) String expected,
                @JsonProperty(value = "expiresAt", required = true) String until,
                @JsonProperty("reason") String reason) {
            return new ExpiryUpdate(parse(expected), parse(until), reason);
        }
        private static Instant parse(String value) {
            if (value == null) return null;
            try { return OffsetDateTime.parse(value).toInstant(); }
            catch (DateTimeException failure) { throw AdminQuery.invalid(); }
        }
        public void validate() {
            ActionReason.validate(reason);
            validateTime(expectedExpiresAt);
            validateTime(expiresAt);
        }

        private static void validateTime(Instant value) {
            if (value != null && (value.isBefore(Instant.EPOCH)
                    || value.isAfter(Instant.parse("9999-12-31T23:59:59.999Z"))
                    || value.getNano() % 1_000_000 != 0)) throw AdminQuery.invalid();
        }
    }
}
