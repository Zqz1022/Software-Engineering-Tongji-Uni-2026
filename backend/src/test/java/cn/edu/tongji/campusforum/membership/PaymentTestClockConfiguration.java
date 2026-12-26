package cn.edu.tongji.campusforum.membership;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration(proxyBeanMethods = false)
class PaymentTestClockConfiguration {
    @Bean
    @Primary
    PaymentFixtures.TestClock paymentClock() {
        return new PaymentFixtures.TestClock();
    }
}
