package it.aboutbits.springboot.emailservice.lib.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.NullUnmarked;
import org.jspecify.annotations.Nullable;

@Entity
@Getter
@Setter
@Table(name = "email_service_email_attachments")
@NullUnmarked
public class EmailAttachment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "email_id")
    private Email email;

    private String fileName;

    private String contentType;

    private String contentId;

    // For an attachment that was passed as a payload: the library stored the payload through the
    // AttachmentDataSource, and this is the reference it got back. Null for a classpath attachment.
    @Nullable
    private Long fileReference;

    // For an attachment that was passed as a classpath resource: its path. Nothing else is stored for it, the content
    // is read from the classpath when the email is sent. Null for a payload attachment.
    @Nullable
    private String classpathResource;
}
