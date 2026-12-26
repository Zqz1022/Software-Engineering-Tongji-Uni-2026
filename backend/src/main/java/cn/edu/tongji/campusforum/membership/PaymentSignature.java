package cn.edu.tongji.campusforum.membership;

import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Base64;

final class PaymentSignature {
    private PaymentSignature() {}

    static void verify(PublicKey key, String signature, byte[]... parts) {
        try {
            var verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(key);
            for (byte[] part : parts) verifier.update(part);
            PaymentVerificationException.require(verifier.verify(Base64.getDecoder().decode(signature)));
        } catch (GeneralSecurityException | IllegalArgumentException failure) {
            throw new PaymentVerificationException("支付签名无效");
        }
    }
}
