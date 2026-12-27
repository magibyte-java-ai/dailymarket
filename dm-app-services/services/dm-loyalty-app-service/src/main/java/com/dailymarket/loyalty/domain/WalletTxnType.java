package com.dailymarket.loyalty.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** wallet_transactions.transaction_type. debit and spend are negative, the rest positive (chk_wallet_transactions_sign). */
public enum WalletTxnType implements DbEnum {
    REFUND("refund"), REFERRAL("referral"), CREDIT("credit"), DEBIT("debit"), SPEND("spend"), RESTORE("restore");

    private final String dbValue;

    WalletTxnType(String v) {
        dbValue = v;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<WalletTxnType> {
        public JpaConverter() {
            super(WalletTxnType.class);
        }
    }
}
