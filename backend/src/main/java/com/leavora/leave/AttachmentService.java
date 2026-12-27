package com.leavora.leave;

import com.leavora.common.Api;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Justificatifs, souvent médicaux : lisibles par leur auteur et les RH seulement.
 * Le nom du fichier sur disque est généré, jamais celui envoyé par le client.
 */
@Service
@Transactional
class AttachmentService {
    private static final int MAX_WAITING = 10;

    private final JdbcClient jdbc;
    private final Clock clock;
    private final Path directory;

    AttachmentService(JdbcClient jdbc, Clock clock, @Value("${leavora.upload-dir}") Path directory) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.directory = directory;
    }

    record Attachment(UUID id, String fileName, String mimeType, long sizeBytes) {
    }

    record Download(String fileName, String mimeType, Resource content) {
    }

    Attachment store(UUID company, UUID user, MultipartFile file) {
        UUID employee = jdbc.sql("""
                        SELECT id FROM employees WHERE company_id = ? AND user_id = ? AND status = 'ACTIVE'
                        FOR NO KEY UPDATE""")
                .params(company, user).query(UUID.class).optional()
                .orElseThrow(() -> Api.unprocessable("Aucune fiche employé active"));
        long waiting = jdbc.sql("SELECT count(*) FROM attachments WHERE employee_id = ? AND request_id IS NULL")
                .param(employee).query(Long.class).single();
        if (waiting >= MAX_WAITING) {
            throw Api.unprocessable("Trop de fichiers en attente d'une demande");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String mime = detect(content);
        String name = cleanName(file.getOriginalFilename());
        String key = UUID.randomUUID().toString();
        UUID id = jdbc.sql("""
                        INSERT INTO attachments (company_id, employee_id, file_name, storage_key, mime_type, size_bytes,
                                                 created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id""")
                .params(company, employee, name, key, mime, content.length, OffsetDateTime.now(clock))
                .query(UUID.class)
                .single();
        try {
            Files.createDirectories(directory);
            Files.write(directory.resolve(key), content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new Attachment(id, name, mime, content.length);
    }

    /** Rattache des fichiers de l'employé qui ne servent pas déjà à une autre demande. */
    void attach(UUID employee, UUID request, Set<UUID> files) {
        if (files.isEmpty()) {
            return;
        }
        int attached = jdbc.sql("""
                        UPDATE attachments SET request_id = :request
                        WHERE id IN (:files) AND employee_id = :employee AND request_id IS NULL""")
                .param("request", request)
                .param("files", files)
                .param("employee", employee)
                .update();
        if (attached != files.size()) {
            throw Api.unprocessable("Justificatif inconnu ou déjà utilisé");
        }
    }

    @Transactional(readOnly = true)
    List<Attachment> of(UUID company, UUID user, boolean hr, UUID request) {
        jdbc.sql("""
                        SELECT r.id FROM leave_requests r JOIN employees e ON e.id = r.employee_id
                        WHERE r.id = ? AND r.company_id = ? AND (e.user_id = ? OR ?)""")
                .params(request, company, user, hr).query(UUID.class).optional().orElseThrow(Api::notFound);
        return jdbc.sql("SELECT id, file_name, mime_type, size_bytes FROM attachments WHERE request_id = ? ORDER BY created_at")
                .param(request)
                .query(Attachment.class)
                .list();
    }

    @Transactional(readOnly = true)
    Download download(UUID company, UUID user, boolean hr, UUID id) {
        record Stored(String fileName, String mimeType, String storageKey) {
        }
        Stored stored = jdbc.sql("""
                        SELECT a.file_name, a.mime_type, a.storage_key
                        FROM attachments a JOIN employees e ON e.id = a.employee_id
                        WHERE a.id = ? AND a.company_id = ? AND (e.user_id = ? OR ?)""")
                .params(id, company, user, hr)
                .query(Stored.class)
                .optional()
                .orElseThrow(Api::notFound);
        return new Download(stored.fileName(), stored.mimeType(),
                new FileSystemResource(directory.resolve(stored.storageKey())));
    }

    /** Les fichiers déposés sans demande sont supprimés après un jour. */
    @Scheduled(cron = "${leavora.accrual-cron}", zone = "Africa/Casablanca")
    void purge() {
        jdbc.sql("DELETE FROM attachments WHERE request_id IS NULL AND created_at < ? RETURNING storage_key")
                .param(OffsetDateTime.now(clock).minus(Duration.ofDays(1)))
                .query(String.class)
                .list()
                .forEach(key -> {
                    try {
                        Files.deleteIfExists(directory.resolve(key));
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
    }

    /** Le type vient du contenu : ni l'extension ni l'en-tête du client ne sont fiables. */
    private static String detect(byte[] content) {
        if (startsWith(content, '%', 'P', 'D', 'F', '-')) {
            return "application/pdf";
        }
        if (startsWith(content, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return "image/png";
        }
        if (startsWith(content, 0xFF, 0xD8, 0xFF)) {
            return "image/jpeg";
        }
        throw Api.unprocessable("Formats acceptés : PDF, PNG, JPEG");
    }

    private static boolean startsWith(byte[] content, int... prefix) {
        byte[] expected = new byte[prefix.length];
        for (int i = 0; i < prefix.length; i++) {
            expected[i] = (byte) prefix[i];
        }
        return content.length >= prefix.length && Arrays.equals(content, 0, prefix.length, expected, 0, prefix.length);
    }

    private static String cleanName(String original) {
        String name = original == null ? "" : original.substring(Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\')) + 1);
        name = name.replaceAll("\\p{Cntrl}", "").strip();
        if (name.isEmpty()) {
            return "justificatif";
        }
        return name.length() > 150 ? name.substring(name.length() - 150) : name;
    }
}
