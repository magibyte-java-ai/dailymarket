package com.dailymarket.order.einvoice;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code dm.order.myinvois.*} (env {@code MYINVOIS_*}). LHDN MyInvois: sandbox (pre-production) URLs by default,
 * production URLs in application-prod.yml. Off by default: staff then mark e-Invoices issued by hand.
 */
@ConfigurationProperties(prefix = "dm.order.myinvois")
public record MyInvoisProperties(
        boolean enabled, String baseUrl, String identityUrl, String portalUrl, String clientId, String clientSecret,
        String onBehalfOf, String sellerTin, String sellerBrn, String sellerSst, String sellerMsic, String sellerName,
        String sellerPhone, String sellerEmail, String sellerAddress, String sellerCity, String sellerPostcode,
        String sellerStateCode, Long pollDelayMs) {

    public static final String SANDBOX = "https://preprod-api.myinvois.hasil.gov.my";

    public MyInvoisProperties {
        if (baseUrl == null || baseUrl.isBlank()) baseUrl = SANDBOX;
        if (identityUrl == null || identityUrl.isBlank()) identityUrl = baseUrl;
        if (portalUrl == null || portalUrl.isBlank()) portalUrl = "https://preprod.myinvois.hasil.gov.my";
        if (sellerSst == null || sellerSst.isBlank()) sellerSst = "NA";
        if (sellerMsic == null || sellerMsic.isBlank()) sellerMsic = "47211";
        if (sellerName == null || sellerName.isBlank()) sellerName = "DailyMarket Sdn Bhd";
        if (sellerStateCode == null || sellerStateCode.isBlank()) sellerStateCode = "10";
        if (pollDelayMs == null || pollDelayMs < 10_000) pollDelayMs = 300_000L;
    }
}
