package com.ifrik.counter.internal;

import com.ifrik.shared.BusinessTime;
import com.ifrik.transfer.CounterRequestView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.util.Matrix;

/** Demande de transfert à signer : une page A4, lisible en noir et blanc. */
final class RequestForm {

    static final String NOTICE = "DEMANDE \u2014 NE CONSTITUE PAS UNE PREUVE D'ENCAISSEMENT";
    static final String DUPLICATE = "DUPLICATA";

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm")
            .withZone(BusinessTime.ZONE);
    /** Police livrée avec PDFBox : elle couvre les lettres latines africaines, absentes des polices PDF de base. */
    private static final String BODY_FONT = "/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf";

    private static final float LEFT = 50;
    private static final float RIGHT = PDRectangle.A4.getWidth() - 50;
    private static final float VALUE = LEFT + 130;
    private static final float LINE = 15;
    /** Niveaux de gris, de 0 (noir) à 1 (blanc). */
    private static final float BLACK = 0;
    private static final float GREY = 0.35f;
    private static final float WATERMARK = 0.88f;

    /** {@code printNumber} : 1 pour l'original. {@code agent} : la personne qui imprime. */
    record Content(CounterRequestView request, int printNumber, String agency, String agent, Instant printedAt,
            String residence, String idType, String idNumber, LocalDate idExpiryDate, String origin,
            String destination) {
    }

    private final PDPageContentStream out;
    private final PDFont body;
    private final PDFont bold;
    private float y;

    private RequestForm(PDPageContentStream out, PDFont body, PDFont bold) {
        this.out = out;
        this.body = body;
        this.bold = bold;
    }

    static byte[] render(Content c) {
        try (PDDocument document = new PDDocument(); InputStream font = PDDocument.class.getResourceAsStream(BODY_FONT)) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            document.getDocumentInformation().setTitle("Demande de transfert " + c.request().reference());
            document.getDocumentCatalog().setLanguage("fr");
            try (PDPageContentStream out = new PDPageContentStream(document, page)) {
                new RequestForm(out, PDType0Font.load(document, Objects.requireNonNull(font)),
                        new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD)).draw(c);
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            document.save(bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Création du PDF impossible", e);
        }
    }

    private void draw(Content c) throws IOException {
        CounterRequestView r = c.request();
        boolean duplicate = c.printNumber() > 1;
        if (duplicate) {
            watermark();
        }
        y = 790;
        text(bold, 20, LEFT, "IFRIK");
        textRight(body, 10, oneLine(c.agency(), 10, 380));
        y -= 14;
        textRight(body, 9, "Enregistrée le " + DATE_TIME.format(r.createdAt()));
        y -= 28;
        text(bold, 15, LEFT, "Demande de transfert");
        textRight(bold, 15, r.reference());
        if (duplicate) {
            y -= 18;
            textRight(bold, 13, DUPLICATE);
        }
        y -= 34;
        box(LEFT, y, RIGHT - LEFT, 26);
        y += 9;
        textCentered(bold, 11, NOTICE);
        y -= 28;
        text(body, 10, LEFT, "Statut au " + DATE_TIME.format(c.printedAt()) + " : " + r.statusLabel());

        section("Client");
        row("Nom", r.clientName());
        row("Téléphone", r.clientPhone());
        row("Pays de résidence", c.residence());
        row("Pièce d'identité", c.idType() + " n° " + c.idNumber() + ", valable jusqu'au "
                + (c.idExpiryDate() == null ? "" : DATE.format(c.idExpiryDate())));

        section("Bénéficiaire");
        row("Nom", r.beneficiary().fullName());
        row("Téléphone", r.beneficiary().phone());
        row("Pays", c.destination());
        row("Mode de réception", payout(r));

        section("Transfert");
        row("Corridor", c.origin() + " vers " + c.destination());
        row("Motif", r.purpose());
        row("Montant envoyé", amount(r.amountXaf()));
        row("Frais (indicatifs)", amount(r.feeXaf()));
        y -= LINE;
        text(bold, 11, LEFT, "Total à verser");
        text(bold, 11, VALUE, amount(r.totalXaf()));

        y -= 40;
        float width = (RIGHT - LEFT - 20) / 2;
        signature(LEFT, width, "Signature du client", r.clientName());
        signature(LEFT + width + 20, width, "Signature et cachet de l'agence", c.agent());

        y = 62;
        line(LEFT, y + 14, RIGHT);
        text(body, 8, LEFT, "Le bénéficiaire n'est payé qu'après confirmation du montant reçu par une agence de collecte"
                + " habilitée, puis autorisation d'IFRIK.");
        y -= 12;
        text(body, 8, LEFT, (duplicate ? "Duplicata n° " + (c.printNumber() - 1) : "Original") + " imprimé le "
                + DATE_TIME.format(c.printedAt()) + " par " + oneLine(c.agent(), 8, 280) + ".");
    }

    private static String payout(CounterRequestView r) {
        Map<String, Object> d = r.beneficiary().payoutDetails();
        return switch (r.beneficiary().payoutMethod()) {
            case BANK_TRANSFER -> "Virement bancaire : " + join(d, "bankName", "accountNumber");
            case CASH_PICKUP -> "Retrait en espèces : " + join(d, "payoutPointName", "payoutPointCity");
            case MOBILE_MONEY -> "Mobile Money : " + join(d, "operatorLabel", "walletPhone");
        };
    }

    private static String join(Map<String, Object> details, String... keys) {
        return Stream.of(keys).map(details::get).filter(Objects::nonNull).map(Object::toString)
                .collect(Collectors.joining(", "));
    }

    static String amount(long xaf) {
        return "%,d".formatted(xaf).replaceAll("\\D", " ") + " FCFA";
    }

    // ---------------------------------------------------------------- dessin

    private void section(String title) throws IOException {
        y -= 32;
        text(bold, 11, LEFT, title);
        line(LEFT, y - 5, RIGHT);
        y -= 5;
    }

    private void row(String label, String value) throws IOException {
        y -= LINE;
        out.setNonStrokingColor(GREY);
        text(body, 10, LEFT, label);
        out.setNonStrokingColor(BLACK);
        for (String part : wrap(value, 10, RIGHT - VALUE)) {
            text(body, 10, VALUE, part);
            y -= LINE - 2;
        }
        y += LINE - 2;
    }

    private void signature(float x, float width, String label, String name) throws IOException {
        float top = y;
        box(x, top - 95, width, 95);
        y = top - 15;
        text(bold, 9, x + 8, label);
        y -= 13;
        text(body, 9, x + 8, oneLine(name, 9, width - 16));
        y = top - 87;
        text(body, 9, x + 8, "Date :");
        y = top;
    }

    private void watermark() throws IOException {
        out.beginText();
        out.setNonStrokingColor(WATERMARK);
        out.setFont(bold, 90);
        out.setTextMatrix(Matrix.getRotateInstance(Math.toRadians(52), 145, 190));
        out.showText(DUPLICATE);
        out.endText();
        out.setNonStrokingColor(BLACK);
    }

    private void text(PDFont font, float size, float x, String value) throws IOException {
        out.beginText();
        out.setFont(font, size);
        out.newLineAtOffset(x, y);
        out.showText(printable(font, value));
        out.endText();
    }

    private void textRight(PDFont font, float size, String value) throws IOException {
        text(font, size, RIGHT - width(font, size, value), value);
    }

    private void textCentered(PDFont font, float size, String value) throws IOException {
        text(font, size, (LEFT + RIGHT - width(font, size, value)) / 2, value);
    }

    private void box(float x, float bottom, float width, float height) throws IOException {
        out.setLineWidth(1);
        out.addRect(x, bottom, width, height);
        out.stroke();
    }

    private void line(float x, float at, float to) throws IOException {
        out.setLineWidth(0.5f);
        out.moveTo(x, at);
        out.lineTo(to, at);
        out.stroke();
    }

    private float width(PDFont font, float size, String value) throws IOException {
        return font.getStringWidth(printable(font, value)) / 1000 * size;
    }

    private String oneLine(String value, float size, float max) throws IOException {
        List<String> lines = wrap(value, size, max);
        return lines.size() == 1 ? lines.getFirst() : lines.getFirst() + "\u2026";
    }

    /** Coupe aux espaces ; un mot plus long que la ligne est coupé où il faut. */
    private List<String> wrap(String value, float size, float max) throws IOException {
        List<String> lines = new ArrayList<>();
        String current = "";
        for (String word : printable(body, value).split(" ")) {
            String longer = current.isEmpty() ? word : current + " " + word;
            if (width(body, size, longer) <= max) {
                current = longer;
                continue;
            }
            if (!current.isEmpty()) {
                lines.add(current);
            }
            while (width(body, size, word) > max) {
                int end = word.length() - 1;
                while (width(body, size, word.substring(0, end)) > max) {
                    end--;
                }
                lines.add(word.substring(0, end));
                word = word.substring(end);
            }
            current = word;
        }
        lines.add(current);
        return lines;
    }

    /** Un caractère que la police n'a pas ferait échouer tout le PDF : il est remplacé par « ? ». */
    private static String printable(PDFont font, String value) {
        if (value == null) {
            return "";
        }
        return value.codePoints().mapToObj(Character::toString).map(ch -> {
            try {
                font.encode(ch);
                return ch;
            } catch (IOException | IllegalArgumentException e) {
                return "?";
            }
        }).collect(Collectors.joining());
    }
}
