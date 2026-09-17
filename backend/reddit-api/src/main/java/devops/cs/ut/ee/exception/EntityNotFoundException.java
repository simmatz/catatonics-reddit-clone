package devops.cs.ut.ee.exception;

import lombok.Getter;

@Getter
public class EntityNotFoundException extends RuntimeException {

    public EntityNotFoundException(String description) {
        super(description);
    }
}
