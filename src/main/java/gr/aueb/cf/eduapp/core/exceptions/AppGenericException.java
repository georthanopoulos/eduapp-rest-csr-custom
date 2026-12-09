package gr.aueb.cf.eduapp.core.exceptions;

import lombok.Getter;

@Getter
public class AppGenericException extends Exception {
    private final String code;

    public AppGenericException(String code, String message) {
        this(code, message, null);
    }

    public AppGenericException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }
}
