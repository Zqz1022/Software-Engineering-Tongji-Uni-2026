package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.common.BusinessException;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/membership")
class MembershipOrderController {
    private final MembershipOrderService orders;
    private final MembershipOrderRecoveryService recovery;
    private final MembershipCheckoutService checkout;

    MembershipOrderController(MembershipOrderService orders, MembershipOrderRecoveryService recovery,
            MembershipCheckoutService checkout) {
        this.checkout = checkout;
        this.orders = orders;
        this.recovery = recovery;
    }

    @GetMapping("/orders")
    MembershipOrderPage listOrders(Principal principal, @RequestParam MultiValueMap<String, String> params) {
        return orders.listOrders(Long.parseLong(principal.getName()), MembershipOrderQuery.parse(params));
    }

    @GetMapping("/orders/{orderId}")
    MembershipOrder getOrder(Principal principal, @PathVariable String orderId,
            @RequestParam Map<String, String> params) {
        rejectParameters(params);
        return orders.getOrder(Long.parseLong(principal.getName()), orderId);
    }

    @PostMapping("/orders/{orderId}/refresh")
    MembershipOrder refreshOrder(Principal principal, @PathVariable String orderId,
            @RequestParam Map<String, String> params) {
        rejectParameters(params);
        return recovery.refreshOrder(Long.parseLong(principal.getName()), orderId);
    }

    @PostMapping("/orders/{orderId}/close")
    MembershipOrder closeOrder(Principal principal, @PathVariable String orderId,
            @RequestParam Map<String, String> params) {
        rejectParameters(params);
        return recovery.closeOrder(Long.parseLong(principal.getName()), orderId);
    }

    private static void rejectParameters(Map<String, String> params) {
        if (!params.isEmpty()) throw new BusinessException(400, "INVALID_REQUEST", "不接受查询参数");
    }

    record Items<T>(List<T> items) {}

    @GetMapping("/plans")
    Items<MembershipPlan> listPlans(Principal principal) {
        return new Items<>(orders.listPlans(Long.parseLong(principal.getName())));
    }

    @GetMapping("/payment-options")
    Items<PaymentChannels.Option> listPaymentOptions(Principal principal) {
        return new Items<>(orders.listPaymentOptions(Long.parseLong(principal.getName())));
    }

    @PostMapping("/orders/{orderId}/checkout")
    PaymentCheckout checkoutOrder(Principal principal, @PathVariable String orderId,
            @RequestBody CheckoutInput input, @RequestParam Map<String, String> params) {
        rejectParameters(params);
        return checkout.checkoutOrder(Long.parseLong(principal.getName()), orderId, input);
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    MembershipOrder createOrder(Principal principal, @RequestBody OrderInput input,
            @RequestParam Map<String, String> params) {
        if (!params.isEmpty()) {
            throw new BusinessException(400, "INVALID_REQUEST", "创建订单不接受查询参数");
        }
        return orders.createOrder(Long.parseLong(principal.getName()), input);
    }
}
