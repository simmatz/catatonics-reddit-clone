package devops.cs.ut.ee.exception;

public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String description) {
        super(description);
    }
}
