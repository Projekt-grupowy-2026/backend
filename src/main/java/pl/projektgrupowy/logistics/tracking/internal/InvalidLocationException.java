package pl.projektgrupowy.logistics.tracking.internal;

import java.util.List;

class InvalidLocationException extends RuntimeException {

    private final List<FieldValidationError> errors;

    InvalidLocationException(String message, List<FieldValidationError> errors) {
        super(message);
        this.errors = List.copyOf(errors);
    }

    List<FieldValidationError> getErrors() {
        return errors;
    }

    record FieldValidationError(String field, String message) {}
}
