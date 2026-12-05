package com.discordia.user.architecture;

import static org.assertj.core.api.Assertions.*;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Prevents profile and avatar business code from acquiring outward framework dependencies. */
class ProfileArchitectureTest {
  private static final Path ROOT = Path.of("src/main/java/com/discordia/user");
  private static final String ANNOTATED_THUMBNAIL_FLOW =
      "application/command/processavatarthumbnail";
  private static final Pattern IMPORT = Pattern.compile("(?m)^import\\s+(?:static\\s+)?([^;]+);");

  @Test
  void profileAndAvatarDomainDependsOnlyOnJavaLombokAndDomain() throws IOException {
    try (var sources = Files.walk(ROOT.resolve("domain"))) {
      for (var path :
          sources
              .filter(p -> p.toString().endsWith(".java"))
              .filter(ProfileArchitectureTest::belongsToProfile)
              .toList()) {
        var imports = IMPORT.matcher(Files.readString(path));
        while (imports.find()) {
          String dependency = imports.group(1);
          assertThat(
                  dependency.startsWith("java.")
                      || dependency.startsWith("lombok.")
                      || dependency.startsWith("com.discordia.user.domain."))
              .as("%s imports outward dependency %s", path, dependency)
              .isTrue();
        }
      }
    }
  }

  @Test
  void profileAndAvatarApplicationDoesNotImportAdaptersConfigurationOrTransactions()
      throws IOException {
    try (var sources = Files.walk(ROOT.resolve("application"))) {
      for (var path :
          sources
              .filter(p -> p.toString().endsWith(".java"))
              .filter(ProfileArchitectureTest::belongsToProfile)
              .toList()) {
        String source = Files.readString(path);
        List<String> forbidden =
            new ArrayList<>(
                List.of(
                    "import com.discordia.user.adapter.",
                    "import com.discordia.user.configuration.",
                    "import jakarta.persistence."));
        // El flujo anotado nuevo declara su límite transaccional con @Transactional.
        // El resto de avatar y perfil conserva los wrappers y no importa Spring transaction.
        if (!belongsToAnnotatedThumbnailFlow(path)) {
          forbidden.add("import org.springframework.transaction.");
        }
        assertThat(source).as("%s", path).doesNotContain(forbidden.toArray(String[]::new));
      }
    }
  }

  private static boolean belongsToAnnotatedThumbnailFlow(Path path) {
    return path.toString().replace('\\', '/').contains(ANNOTATED_THUMBNAIL_FLOW);
  }

  private static boolean belongsToProfile(Path path) {
    String name = path.toString().toLowerCase();
    return name.contains("profile")
        || name.contains("avatar")
        || name.contains("signedurlprovider")
        || name.contains("signeduploadurl");
  }
}
