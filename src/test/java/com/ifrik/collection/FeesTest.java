package com.ifrik.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FeesTest {

    @ParameterizedTest(name = "{0} XAF à {1} pb : {2} XAF de frais")
    @CsvSource({
            "5000000, 150, 75000",
            "1500000, 150, 22500",
            "250000, 150, 3750",
            "1, 150, 0",
            "33, 150, 0",
            "34, 150, 1",      // 0,51 arrondi au franc le plus proche
            "100, 50, 1",      // 0,5 arrondi vers le haut
            "99, 50, 0",
            "1000, 0, 0"})
    void roundsToTheNearestFranc(long amount, int bp, long expectedFee) {
        assertThat(Fees.fee(amount, bp)).isEqualTo(expectedFee);
    }

    @Test
    void refusesOverflowInsteadOfWrappingAround() {
        assertThatThrownBy(() -> Fees.fee(Long.MAX_VALUE / 10, 10_000)).isInstanceOf(ArithmeticException.class);
    }
}
