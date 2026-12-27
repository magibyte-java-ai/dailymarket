package com.dailymarket.order.einvoice;

/** LHDN e-Invoice behind an interface; {@link MyInvoisClient} talks to MyInvois. */
public interface EinvoiceGateway {

    /** Submits one signed-or-unsigned UBL JSON document. */
    Submission submit(String orderNumber, String documentJson);

    /** Validation status of a submitted document. */
    DocumentStatus status(String documentUuid);

    /** {@code accepted=false}: rejected at submission ({@code error} says why). */
    record Submission(boolean accepted, String submissionUid, String uuid, String error) {}

    /** {@code status}: Submitted | Valid | Invalid | Cancelled. {@code link}: public validation link (QR). */
    record DocumentStatus(String status, String longId, String link, String error) {
        public boolean valid() {
            return "Valid".equalsIgnoreCase(status);
        }

        public boolean finalFailure() {
            return "Invalid".equalsIgnoreCase(status) || "Cancelled".equalsIgnoreCase(status);
        }
    }
}
