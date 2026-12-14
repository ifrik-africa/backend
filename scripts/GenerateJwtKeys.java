import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Génère une paire de clés RSA 2048 pour signer les jetons d'accès (RS256) et l'écrit dans un fichier d'environnement,
 * sur une ligne chacune (base64 de la clé privée PKCS#8 et de la clé publique X.509).
 *
 * Usage : java scripts/GenerateJwtKeys.java .env
 *
 * Les lignes IFRIK_JWT_PRIVATE_KEY et IFRIK_JWT_PUBLIC_KEY existantes sont remplacées, le reste du fichier est gardé.
 * Ne versionnez jamais ce fichier.
 */
public class GenerateJwtKeys {

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            System.err.println("Usage : java scripts/GenerateJwtKeys.java <fichier .env>");
            System.exit(2);
        }
        Path target = Path.of(args[0]);
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        String privateKey = Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
        String publicKey = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());

        List<String> lines = new ArrayList<>();
        if (Files.exists(target)) {
            for (String line : Files.readAllLines(target, StandardCharsets.UTF_8)) {
                if (!line.startsWith("IFRIK_JWT_PRIVATE_KEY=") && !line.startsWith("IFRIK_JWT_PUBLIC_KEY=")) {
                    lines.add(line);
                }
            }
        }
        lines.add("IFRIK_JWT_PRIVATE_KEY=" + privateKey);
        lines.add("IFRIK_JWT_PUBLIC_KEY=" + publicKey);
        write(target, lines);
        System.out.println("Clés JWT écrites dans " + target.toAbsolutePath()
                + ". Les jetons déjà émis avec l'ancienne clé ne sont plus valides.");
    }

    private static void write(Path target, List<String> lines) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.write(target, lines, StandardCharsets.UTF_8);
    }
}
