package cn.edu.tongji.campusforum.membership;

import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;

@Mapper
interface PaymentTransactionMapper {
    record Trade(PaymentChannel channel, String merchantId, String appId, String providerTradeId,
            long amountFen, String currency) {
        boolean matches(VerifiedPayment payment) {
            return channel == payment.channel() && merchantId.equals(payment.merchantId())
                    && appId.equals(payment.appId()) && providerTradeId.equals(payment.providerTradeId())
                    && amountFen == payment.amountFen() && currency.equals(payment.currency());
        }
    }

    @Select("""
            SELECT channel, merchant_id, app_id, provider_trade_id, amount_fen, currency
            FROM payment_transaction WHERE order_id = #{orderId} FOR UPDATE
            """)
    @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
    Trade lockTrade(String orderId);

    @Select("""
            SELECT order_id FROM payment_transaction WHERE channel = #{channel}
              AND merchant_id = #{merchantId} AND provider_trade_id = #{providerTradeId}
            """)
    String tradeOwner(VerifiedPayment payment);

    @Insert("""
            INSERT INTO payment_transaction
              (order_id, channel, merchant_id, app_id, provider_trade_id, amount_fen, currency, paid_at, verified_at)
            VALUES (#{payment.orderId}, #{payment.channel}, #{payment.merchantId}, #{payment.appId},
                    #{payment.providerTradeId}, #{payment.amountFen}, #{payment.currency}, #{paidAt}, #{verifiedAt})
            """)
    void insert(VerifiedPayment payment, LocalDateTime paidAt, LocalDateTime verifiedAt);
}
