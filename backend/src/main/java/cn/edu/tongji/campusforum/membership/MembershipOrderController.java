package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.common.BusinessException;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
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

    MembershipOrderController(MembershipOrderService orders) {
        this.orders = orders;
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
