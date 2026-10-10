package code.filipesz.docshelper.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record NoteDocument(
        int version,
        @NotNull NoteMode mode,
        String title,
        @Size(max = 100_000) String text,
        PaperPattern pattern,
        @Pattern(regexp = "#[0-9a-fA-F]{6}") String paperColor,
        @Size(max = MAX_PAGES) List<@NotNull @Valid Page> pages
) {
    public static final int CURRENT_VERSION = 2;
    public static final int MAX_PAGES = 50;
    public static final String DEFAULT_PAPER_COLOR = "#fffaf1";

    public enum NoteMode { TEXT, NOTEBOOK }
    public enum DrawingTool { PEN, HIGHLIGHTER, IMAGE, TEXT }
    public enum PaperPattern { GRID, LINED, PLAIN }

    public record Page(
            @NotNull @Size(max = 800) List<@NotNull @Valid Stroke> strokes
    ) {}

    /**
     * Kreska pióra/zakreślacza, wklejony obraz (tool = IMAGE) albo pole tekstowe (tool = TEXT).
     * Obraz: points = [lewy górny róg, prawy dolny róg], image = data URL (PNG/JPEG/WEBP/GIF).
     * Tekst: points = [lewy górny róg], width = rozmiar czcionki w px kartki, text = treść.
     */
    public record Stroke(
            @NotNull DrawingTool tool,
            @NotBlank @Pattern(regexp = "#[0-9a-fA-F]{6}") String color,
            @NotNull @DecimalMin("1") @DecimalMax("36") BigDecimal width,
            @NotEmpty @Size(max = 10_000) List<@NotNull @Valid Point> points,
            @Size(max = 4_000_000) @Pattern(regexp = "data:image/(png|jpeg|webp|gif);base64,[A-Za-z0-9+/=]+") String image,
            @Size(max = 5_000) String text
    ) {
        public Stroke(DrawingTool tool, String color, BigDecimal width, List<Point> points) {
            this(tool, color, width, points, null, null);
        }
    }

    public record Point(
            @NotNull @DecimalMin("0") @DecimalMax("1") BigDecimal x,
            @NotNull @DecimalMin("0") @DecimalMax("1") BigDecimal y
    ) {}
}
