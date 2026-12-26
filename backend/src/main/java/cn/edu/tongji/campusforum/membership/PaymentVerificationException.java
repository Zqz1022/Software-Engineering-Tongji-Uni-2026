package cn.edu.tongji.campusforum.membership;

class PaymentVerificationException extends RuntimeException {
    PaymentVerificationException(String message) { super(message); }

    static void require(boolean valid) {
        if (!valid) throw new PaymentVerificationException("支付信息核验失败");
    }
}
