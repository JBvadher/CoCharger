package com.evshare.address;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evshare.common.error.ApiException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class AddressRequestTest {

    static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    static AddressRequest valid() {
        return new AddressRequest(AddressType.HOME, " Home ", " 12 MG Road ", " ", null, "Indiranagar", " Bengaluru ",
                "Karnataka", "560038", null, new BigDecimal("12.971599"), new BigDecimal("77.594566"));
    }

    @Test
    void validRequestPassesAndIsNormalised() {
        assertThat(VALIDATOR.validate(valid())).isEmpty();
        AddressRequest.Normalized n = valid().normalize();
        assertThat(n.label()).isEqualTo("Home");
        assertThat(n.line1()).isEqualTo("12 MG Road");
        assertThat(n.line2()).isNull();
        assertThat(n.city()).isEqualTo("Bengaluru");
        assertThat(n.countryCode()).as("default country").isEqualTo("IN");
    }

    @Test
    void requiredFieldsLengthsAndCoordinatesAreValidated() {
        AddressRequest bad = new AddressRequest(null, "x".repeat(61), "", null, null, null, "", null, "!",
                "IND", new BigDecimal("91"), null);
        assertThat(fields(VALIDATOR.validate(bad)))
                .contains("type", "label", "line1", "city", "postalCode", "countryCode", "latitude",
                        "coordinatesPaired");
        AddressRequest precise = new AddressRequest(AddressType.HOME, null, "a", null, null, null, "b", null,
                "560038", null, new BigDecimal("12.1234567"), new BigDecimal("77.1"));
        assertThat(fields(VALIDATOR.validate(precise))).containsExactly("latitude");
    }

    @Test
    void chargerSiteAddressesCannotBeManagedHere() {
        AddressRequest site = new AddressRequest(AddressType.CHARGER_SITE, null, "a", null, null, null, "b", null,
                "560038", null, null, null);
        assertThatThrownBy(site::normalize).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.fieldErrors().getFirst().field()).isEqualTo("type"));
    }

    @Test
    void indianAddressesNeedASixDigitPinButOtherCountriesDoNot() {
        AddressRequest shortPin = new AddressRequest(AddressType.BILLING, null, "a", null, null, null, "b", null,
                "56003", "in", null, null);
        assertThatThrownBy(shortPin::normalize).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.fieldErrors().getFirst().code()).isEqualTo("INVALID_PIN_CODE"));
        AddressRequest uk = new AddressRequest(AddressType.BILLING, null, "a", null, null, null, "London", null,
                "sw1a 1aa", "gb", null, null);
        AddressRequest.Normalized n = uk.normalize();
        assertThat(n.countryCode()).isEqualTo("GB");
        assertThat(n.postalCode()).isEqualTo("SW1A 1AA");
    }

    private static Set<String> fields(Set<ConstraintViolation<AddressRequest>> violations) {
        return violations.stream().map(v -> v.getPropertyPath().toString()).collect(Collectors.toSet());
    }
}
