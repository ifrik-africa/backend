package com.ifrik.document.internal;

import com.ifrik.document.FileStorage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Fichiers rangés à plat dans un dossier, sous un identifiant aléatoire. Aucun dossier n'est servi en statique. */
@Component
class LocalDiskFileStorage implements FileStorage {

    private static final Pattern KEY = Pattern.compile("^[a-f0-9]{32}$");

    private final Path root;

    LocalDiskFileStorage(StorageProperties properties) throws IOException {
        this.root = Path.of(properties.dir()).toAbsolutePath().normalize();
        Files.createDirectories(root);
    }

    @Override
    public void write(String key, byte[] content) throws IOException {
        Path target = resolve(key);
        Path temp = Files.createTempFile(root, ".upload-", ".tmp");
        try {
            Files.write(temp, content);
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    @Override
    public InputStream read(String key) throws IOException {
        return Files.newInputStream(resolve(key));
    }

    @Override
    public void delete(String key) throws IOException {
        Files.deleteIfExists(resolve(key));
    }

    @Override
    public List<StoredObject> list() throws IOException {
        List<StoredObject> result = new ArrayList<>();
        try (Stream<Path> files = Files.list(root)) {
            for (Path p : files.toList()) {
                String name = p.getFileName().toString();
                if (Files.isRegularFile(p) && KEY.matcher(name).matches()) {
                    result.add(new StoredObject(name, Files.getLastModifiedTime(p).toInstant()));
                }
            }
        }
        return result;
    }

    private Path resolve(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("Clé de stockage invalide");
        }
        return root.resolve(key);
    }
}
