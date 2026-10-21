package devops.cs.ut.ee.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class NoHtmlValidatorTest {

    private final NoHtmlValidator validator = new NoHtmlValidator();

    @ParameterizedTest
    @ValueSource(strings = {"hello world", "a < b", "x<y", "if (a<b) {}", "Tom & Jerry", "line 1\nline 2"})
    void acceptsPlainText(String text) {
        assertThat(validator.isValid(text, null)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<script>alert(1)</script>",
        "<img src=x onerror=alert(1)>",
        "\"><svg onload=alert(1)>",
        "<b>bold</b>",
        "text <!-- c --> text",
        "<a href=\"javascript:alert(1)\">x</a>"
    })
    void rejectsMarkup(String text) {
        assertThat(validator.isValid(text, null)).isFalse();
    }

    @Test
    void acceptsNullAndEmpty() {
        assertThat(validator.isValid(null, null)).isTrue();
        assertThat(validator.isValid("", null)).isTrue();
    }
}
