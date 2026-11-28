package ma.kulha.merchant.verification;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "kulha.documents.ocr", name = "enabled", havingValue = "true")
public class TesseractOcrProvider implements OcrProvider {
    private final String tesseractCommand;
    private final String pdfToImageCommand;
    private final String languages;

    public TesseractOcrProvider(
            @Value("\${kulha.documents.ocr.tesseract-command:tesseract}") String tesseractCommand,
            @Value("\${kulha.documents.ocr.pdf-to-image-command:pdftoppm}") String pdfToImageCommand,
            @Value("\${kulha.documents.ocr.languages:ara+fra}") String languages) {
        this.tesseractCommand = tesseractCommand;
        this.pdfToImageCommand = pdfToImageCommand;
        this.languages = languages;
    }

    @Override
    public Map<String, Object> extract(byte[] document, String contentType, String documentType) {
        Path temporaryDirectory = null;
        try {
            temporaryDirectory = Files.createTempDirectory("kulha-ocr-");
            List<Path> images = prepareImages(document, contentType, temporaryDirectory);
            List<String> pages = new ArrayList<>();
            int pageNumber = 0;
            for (Path image : images) {
                Path output = temporaryDirectory.resolve("page-" + pageNumber + ".txt");
                Path error = temporaryDirectory.resolve("page-" + pageNumber + ".err");
                run(List.of(tesseractCommand, image.toString(), "stdout", "-l", languages, "--psm", "6"), output, error);
                pages.add(Files.readString(output).strip());
                pageNumber++;
            }
            String text = String.join("\n", pages).strip();
            if (text.isBlank()) return Map.of("status", "NO_TEXT", "engine", "TESSERACT", "language", languages);
            return Map.of("status", "EXTRACTED", "engine", "TESSERACT", "language", languages, "text", text);
        } catch (Exception e) {
            return Map.of("status", "FAILED", "engine", "TESSERACT");
        } finally {
            if (temporaryDirectory != null) deleteTree(temporaryDirectory);
        }
    }

    private List<Path> prepareImages(byte[] document, String contentType, Path directory) throws IOException, InterruptedException {
        if ("image/jpeg".equals(contentType) || "image/png".equals(contentType)) {
            Path image = directory.resolve("document" + ("image/png".equals(contentType) ? ".png" : ".jpg"));
            Files.write(image, document);
            return List.of(image);
        }
        if (!"application/pdf".equals(contentType)) throw new IllegalArgumentException("Unsupported OCR content type");
        Path pdf = directory.resolve("document.pdf");
        Path prefix = directory.resolve("page");
        Path output = directory.resolve("convert.out");
        Path error = directory.resolve("convert.err");
        Files.write(pdf, document);
        run(List.of(pdfToImageCommand, "-f", "1", "-l", "2", "-r", "250", "-png", pdf.toString(), prefix.toString()), output, error);
        try (Stream<Path> files = Files.list(directory)) {
            List<Path> images = files.filter(path -> path.getFileName().toString().matches("page-[0-9]+\\.png"))
                    .sorted(Comparator.comparing(Path::toString)).toList();
            if (images.isEmpty()) throw new IOException("PDF conversion produced no pages");
            return images;
        }
    }

    private void run(List<String> command, Path output, Path error) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).redirectOutput(output.toFile()).redirectError(error.toFile()).start();
        if (!process.waitFor(Duration.ofSeconds(45).toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)) {
            process.destroyForcibly();
            throw new IOException("OCR process timed out");
        }
        if (process.exitValue() != 0) throw new IOException("OCR process failed");
    }

    private void deleteTree(Path directory) {
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }
}
