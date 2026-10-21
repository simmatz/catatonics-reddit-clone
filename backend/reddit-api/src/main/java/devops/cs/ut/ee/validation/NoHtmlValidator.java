package devops.cs.ut.ee.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.jsoup.Jsoup;
import org.jsoup.nodes.TextNode;

public class NoHtmlValidator implements ConstraintValidator<NoHtml, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }

        var body = Jsoup.parseBodyFragment(value).body();

        return body.childNodeSize() == 0 || (body.childNodeSize() == 1 && body.childNode(0) instanceof TextNode);
    }
}
