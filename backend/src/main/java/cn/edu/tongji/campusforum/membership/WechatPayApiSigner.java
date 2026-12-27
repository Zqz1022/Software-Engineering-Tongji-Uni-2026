package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentVerificationException.require;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.net.http.HttpHeaders;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.Signature;
import java.time.Clock;
import java.util.Base64;
import java.util.UUID;

record WechatPayApiSigner(WechatPayLiveConfig config, Clock clock) {
    private static final String[] HEADERS = {"Wechatpay-Timestamp", "Wechatpay-Nonce", "Wechatpay-Serial", "Wechatpay-Signature"};

    String authorization(String method, String pathAndQuery, String body) {
        long seconds = clock.instant().getEpochSecond();
        String nonce = UUID.randomUUID().toString().replace("-", "");
        String message = method + "\n" + pathAndQuery + "\n" + seconds + "\n" + nonce + "\n" + body + "\n";
        try {
            var signer = Signature.getInstance("SHA256withRSA");
            signer.initSign(config.privateKey());
            signer.update(message.getBytes(UTF_8));
            return "WECHATPAY2-SHA256-RSA2048 mchid=\"" + config.mchId() + "\",nonce_str=\"" + nonce
                    + "\",timestamp=\"" + seconds + "\",serial_no=\"" + config.merchantSerial()
                    + "\",signature=\"" + Base64.getEncoder().encodeToString(signer.sign()) + "\"";
        } catch (GeneralSecurityException invalid) {
            throw new PaymentGatewayUnavailableException();
        }
    }

    void verifyResponse(HttpHeaders headers, byte[] body, boolean allowUnsignedEmpty) {
        if (allowUnsignedEmpty && body.length == 0 && java.util.Arrays.stream(HEADERS)
                .allMatch(name -> headers.allValues(name).isEmpty())) return;
        String[] values = new String[4];
        for (int index = 0; index < HEADERS.length; index++) {
            var entries = headers.allValues(HEADERS[index]);
            require(entries.size() == 1);
            values[index] = entries.getFirst();
        }
        verify(body, new WechatNotificationHeaders(values[0], values[1], values[2], values[3]),
                config.platformPublicKeyId(), config.platformPublicKey(), clock);
    }

    static void verify(byte[] body, WechatNotificationHeaders headers, String serial, PublicKey key, Clock clock) {
        for (String value : new String[]{headers.timestamp(), headers.nonce(), headers.serial(), headers.signature()}) {
            require(value != null && !value.isBlank() && value.length() <= 2048);
        }
        require(headers.serial().equals(serial) && headers.timestamp().matches("[0-9]+"));
        try {
            long timestamp = Long.parseLong(headers.timestamp());
            long now = clock.instant().getEpochSecond();
            require(timestamp >= now - 300 && timestamp <= now + 300);
            byte[] prefix = (headers.timestamp() + "\n" + headers.nonce() + "\n").getBytes(UTF_8);
            PaymentSignature.verify(key, headers.signature(), prefix, body, new byte[]{'\n'});
        } catch (NumberFormatException invalid) {
            throw new PaymentVerificationException("支付时间戳无效");
        }
    }
}
