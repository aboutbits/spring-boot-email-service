package it.aboutbits.springboot.emailservice.lib;

import it.aboutbits.springboot.emailservice.lib.model.Email;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

@NullMarked
public record EmailAttachmentDto(
        long id,

        Email email,

        String fileName,

        String contentType,

        @Nullable
        String contentId,

        // For an attachment that was passed as a payload: the library stored the payload through the
        // AttachmentDataSource, and this is the reference it got back. Null for a classpath attachment.
        @Nullable
        Long fileReference,

        // For an attachment that was passed as a classpath resource: its path. The library stores nothing else for it
        // and reads the content from the classpath when it sends the email. Null for a payload attachment.
        @Nullable
        String classpathResource
) {
}
