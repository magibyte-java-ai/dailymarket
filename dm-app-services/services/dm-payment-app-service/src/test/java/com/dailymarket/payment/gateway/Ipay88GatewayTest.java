package com.dailymarket.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dailymarket.payment.config.Ipay88Properties;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class Ipay88GatewayTest {

    private final Ipay88Gateway gateway = new Ipay88Gateway(
            new Ipay88Properties("M0000", "secret", null, "https://shop/return", "https://api/backend", true, null));

    @Test
    void requestSignatureFollowsIpay88Spec() {
        var r = gateway.redirect(new PaymentGateway.RedirectRequest("DM-888801", "2", new BigDecimal("78.92"), "MYR", "Order"));
        assertThat(r.formFields()).containsEntry("Amount", "78.92").containsEntry("SignatureType", "SHA256");
        assertThat(r.formFields().get("Signature")).isEqualTo(Ipay88Gateway.sha256("secret" + "M0000" + "DM-888801" + "7892" + "MYR"));
        assertThat(r.url()).isEqualTo("https://payment.ipay88.com.my/epayment/entry.asp");
    }

    @Test
    void verifiesResponseSignatureAndRejectsTampering() {
        String sig = Ipay88Gateway.sha256("secret" + "M0000" + "6" + "DM-888802" + "6140" + "MYR" + "1");
        assertThat(gateway.verifyResult(new PaymentGateway.ResultSignature("6", "DM-888802", new BigDecimal("61.40"), "MYR", "1", sig))).isTrue();
        assertThat(gateway.verifyResult(new PaymentGateway.ResultSignature("6", "DM-888802", new BigDecimal("61.40"), "MYR", "1", sig.toUpperCase()))).isTrue();
        assertThat(gateway.verifyResult(new PaymentGateway.ResultSignature("6", "DM-888802", new BigDecimal("6.14"), "MYR", "1", sig))).isFalse();
        assertThat(gateway.verifyResult(new PaymentGateway.ResultSignature("6", "DM-888802", new BigDecimal("61.40"), "MYR", "0", sig))).isFalse();
        assertThat(gateway.verifyResult(new PaymentGateway.ResultSignature("6", "DM-888802", new BigDecimal("61.40"), "MYR", "1", null))).isFalse();
    }

    @Test
    void sandboxMovesNoMoneyButCompletes() {
        var r = gateway.refund("T1", "DM-1", "RF-1", new BigDecimal("5.00"));
        assertThat(r.completed()).isTrue();
        assertThat(r.reference()).startsWith("SBX-R-");
    }

    @Test
    void refusesToStartWithoutMerchantKey() {
        assertThatThrownBy(() -> new Ipay88Gateway(new Ipay88Properties("M0000", "", null, null, null, false, null)))
                .isInstanceOf(IllegalStateException.class);
    }
}
