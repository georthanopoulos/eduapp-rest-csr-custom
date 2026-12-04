package gr.aueb.cf.eduapp.core.events;

public record PasswordChangedEvent(

        String recipientEmail,    // Sensitive data 1
        String username             // Sensitive data 2
) {

    @Override
    public String toString() {
        return "PasswordChangedEvent{recipientEmail='*****', username='*****'}";
    }
}
