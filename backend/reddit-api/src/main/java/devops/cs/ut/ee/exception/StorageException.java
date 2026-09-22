package devops.cs.ut.ee.exception;

public class StorageException extends RuntimeException {

    public StorageException(String description, Throwable cause) {
        super(description, cause);
    }
}
