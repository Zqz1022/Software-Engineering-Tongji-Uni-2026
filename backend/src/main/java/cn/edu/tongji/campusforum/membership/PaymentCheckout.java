package cn.edu.tongji.campusforum.membership;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Instant;

record PaymentCheckout(String orderId, CheckoutMode mode, String url,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSX", timezone = "UTC") Instant expiresAt) {
    @Override
    public String toString() { return "PaymentCheckout[orderId=" + orderId + ", mode=" + mode + "]"; }
}
