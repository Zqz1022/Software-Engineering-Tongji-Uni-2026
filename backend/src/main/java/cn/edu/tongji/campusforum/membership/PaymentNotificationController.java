package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentVerificationException.require;

import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments")
class PaymentNotificationController {
    private static final Logger LOG = LoggerFactory.getLogger(PaymentNotificationController.class);
    private static final int MAX_BODY = 1024 * 1024;
    private final PaymentGateway gateway;
    private final PaymentResultService results;

    PaymentNotificationController(PaymentGateway gateway, PaymentResultService results) {
        this.gateway = gateway;
        this.results = results;
    }

    @PostMapping("/alipay/notify")
    ResponseEntity<String> alipay(HttpServletRequest request) {
        try {
            requireContent(request, MediaType.APPLICATION_FORM_URLENCODED);
            var form = new HashMap<String, String>();
            request.getParameterMap().forEach((name, values) -> {
                require(values.length == 1);
                form.put(name, values[0]);
            });
            results.applyVerifiedResult(gateway.verifyAlipayNotification(form));
            return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body("success");
        } catch (PaymentVerificationException invalid) {
            LOG.warn("Alipay notification rejected: verification failed");
            return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body("failure");
        } catch (Exception failure) {
            LOG.error("Alipay notification failed category={}", failure.getClass().getSimpleName());
            return ResponseEntity.internalServerError().contentType(MediaType.TEXT_PLAIN).body("failure");
        }
    }

    record WechatNotificationFailure(String code, String message) {}

    @PostMapping("/wechat/notify")
    ResponseEntity<WechatNotificationFailure> wechat(HttpServletRequest request) {
        try {
            requireContent(request, MediaType.APPLICATION_JSON);
            var headers = new WechatNotificationHeaders(header(request, "Wechatpay-Timestamp"),
                    header(request, "Wechatpay-Nonce"), header(request, "Wechatpay-Serial"),
                    header(request, "Wechatpay-Signature"));
            byte[] body = request.getInputStream().readNBytes(MAX_BODY + 1);
            require(body.length <= MAX_BODY);
            results.applyVerifiedResult(gateway.verifyWechatNotification(body, headers));
            return ResponseEntity.noContent().build();
        } catch (PaymentVerificationException invalid) {
            LOG.warn("WeChat notification rejected: verification failed");
            return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON)
                    .body(new WechatNotificationFailure("FAIL", "支付通知核验失败"));
        } catch (Exception failure) {
            LOG.error("WeChat notification failed category={}", failure.getClass().getSimpleName());
            return ResponseEntity.internalServerError().contentType(MediaType.APPLICATION_JSON)
                    .body(new WechatNotificationFailure("FAIL", "支付结果保存失败，请稍后重试"));
        }
    }

    private static String header(HttpServletRequest request, String name) {
        var values = request.getHeaders(name);
        require(values.hasMoreElements());
        String value = values.nextElement();
        require(!values.hasMoreElements());
        return value;
    }

    private static void requireContent(HttpServletRequest request, MediaType expected) {
        try {
            require(request.getQueryString() == null && request.getContentType() != null
                    && expected.includes(MediaType.parseMediaType(request.getContentType())));
        } catch (InvalidMediaTypeException invalid) {
            throw new PaymentVerificationException("通知格式无效");
        }
    }
}
