package com.evshare.host;

/**
 * Accepted verification documents and the check each one belongs to. For Aadhaar, hosts are
 * asked to upload the masked Aadhaar (only the last 4 digits visible).
 */
public enum DocumentType {
    AADHAAR(VerificationType.IDENTITY),
    PAN(VerificationType.IDENTITY),
    PASSPORT(VerificationType.IDENTITY),
    DRIVING_LICENCE(VerificationType.IDENTITY),
    VOTER_ID(VerificationType.IDENTITY),
    GST_CERTIFICATE(VerificationType.BUSINESS_REGISTRATION),
    CERTIFICATE_OF_INCORPORATION(VerificationType.BUSINESS_REGISTRATION),
    UDYAM_CERTIFICATE(VerificationType.BUSINESS_REGISTRATION),
    SHOP_ESTABLISHMENT_LICENCE(VerificationType.BUSINESS_REGISTRATION),
    PARTNERSHIP_DEED(VerificationType.BUSINESS_REGISTRATION);

    private final VerificationType verificationType;

    DocumentType(VerificationType verificationType) {
        this.verificationType = verificationType;
    }

    public VerificationType verificationType() {
        return verificationType;
    }
}
