package com.discordia.user.domain.model.valueObject;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.user.domain.exception.InvalidPinException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class PinTest {

  @ParameterizedTest
  @ValueSource(strings = {"123456", "000000", "123456789012"})
  void shouldAcceptBetweenSixAndTwelveDigits(String value) {
    assertThat(new Pin(value).value()).isEqualTo(value);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", "12345", "1234567890123", "12345a", " 123456", "12 3456", "١٢٣٤٥٦"})
  void shouldRejectInvalidPins(String value) {
    assertThatThrownBy(() -> new Pin(value)).isInstanceOf(InvalidPinException.class);
  }

  @Test
  void shouldNotExposeTheValueInToString() {
    assertThat(new Pin("482915").toString()).doesNotContain("482915");
  }
}
