package devops.cs.ut.ee.exception;

public class InvalidFileException extends RuntimeException {

    public InvalidFileException(String description) {
        super(description);
    }
}
