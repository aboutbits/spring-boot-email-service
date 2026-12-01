package it.aboutbits.springboot.emailservice.lib.application;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Builder;
import lombok.Singular;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

@Builder
@NullMarked
public record EmailParameter(
        @NotBlank
        String subject,

        @Singular
        @NotEmpty
        List<String> recipients,

        String textBody,

        @Nullable
        String htmlBody,

        @NotBlank
        String fromAddress,
        @NotBlank
        String fromName,

        @Nullable
        String replyToAddress,
        @Nullable
        String replyToName,

        @Singular
        Set<@Valid Attachment> attachments
) {
    // the "cid:" scheme is case-insensitive, the contentId itself is not
    private static final Pattern CID_REFERENCE_PATTERN = Pattern.compile(
            "cid:([^\\s\"'<>]+)",
            Pattern.CASE_INSENSITIVE
    );

    @AssertTrue(message = "each inline attachment contentId must be referenced in the htmlBody as cid:contentId")
    public boolean isInlineAttachmentsValid() {
        var contentIds = inlineContentIds();
        if (contentIds.isEmpty()) {
            return true;
        }

        if (htmlBody == null) {
            return false;
        }

        var referencedContentIds = new HashSet<String>();
        var matcher = CID_REFERENCE_PATTERN.matcher(htmlBody);
        while (matcher.find()) {
            referencedContentIds.add(matcher.group(1));
        }

        return referencedContentIds.containsAll(contentIds);
    }

    @AssertTrue(message = "each inline attachment contentId must be unique")
    public boolean isInlineAttachmentContentIdsUnique() {
        var contentIds = inlineContentIds();
        return contentIds.size() == new HashSet<>(contentIds).size();
    }

    private List<String> inlineContentIds() {
        return attachments.stream()
                .map(Attachment::contentId)
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * An attachment takes its content from exactly one source, {@code payload} or {@code classpathResource}.
     *
     * @param payload           the content as a stream. It is copied into the
     *                          {@link it.aboutbits.springboot.emailservice.lib.AttachmentDataSource} while the email
     *                          is queued, and released again after the email is sent.
     * @param classpathResource the content as a path that starts at the root of the classpath, for example
     *                          {@code /templates/mail/images/logo.png} for a file in
     *                          {@code src/main/resources/templates/mail/images}. The leading slash is optional, and
     *                          a {@code classpath:} prefix is not allowed. The path must be a fixed value of the
     *                          application. Never build it from user input, because any file on the classpath can be
     *                          attached, for example {@code application.yml}. Only the path is stored: the content is
     *                          read from the classpath each time the email is sent, and the
     *                          {@link it.aboutbits.springboot.emailservice.lib.AttachmentDataSource} is not used.
     * @param contentId         if set, the attachment is embedded inline and can be referenced in the htmlBody as
     *                          {@code cid:contentId}
     */
    @Builder
    public record Attachment(
            @Nullable
            InputStream payload,
            @Nullable
            String classpathResource,
            @NotBlank
            String fileName,
            @NotBlank
            String contentType,
            @Nullable
            String contentId
    ) {
        @AssertTrue(message = "exactly one of payload and classpathResource must be set")
        public boolean isSourceValid() {
            return (payload == null) != (classpathResource == null);
        }
    }
}
