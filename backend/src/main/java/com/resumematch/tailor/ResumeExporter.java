package com.resumematch.tailor;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.ListItem;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import com.resumematch.resume.Education;

/**
 * Writes a tailored resume as Word (Apache POI) or PDF (OpenPDF). Both use the same simple,
 * ATS-friendly layout: one column, plain headings, real bullet text (no images or tables).
 */
@Component
public class ResumeExporter {

    /** Name and contact line are typed in at export time only; they are never stored. */
    public record Header(String name, String contactLine) {
    }

    public byte[] docx(TailoredResume t, List<Education> education, Header header) {
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (notBlank(header.name())) run(doc.createParagraph(), header.name(), 18, true, false);
            if (notBlank(header.contactLine())) run(doc.createParagraph(), header.contactLine(), 10, false, false);
            if (notBlank(t.headline())) run(doc.createParagraph(), t.headline(), 12, true, false);
            if (notBlank(t.summary())) {
                docxHeading(doc, "Summary");
                run(doc.createParagraph(), t.summary(), 10.5, false, false);
            }
            if (!t.skills().isEmpty()) {
                docxHeading(doc, "Skills");
                run(doc.createParagraph(), String.join(" · ", t.skills()), 10.5, false, false);
            }
            if (!t.experiences().isEmpty()) {
                docxHeading(doc, "Experience");
                for (TailoredExperience e : t.experiences()) {
                    XWPFParagraph p = doc.createParagraph();
                    p.setSpacingAfter(40);
                    run(p, e.title() + " — " + e.company(), 11, true, false);
                    run(p, "   " + dates(e.startDate(), e.endDate()), 10, false, true);
                    for (TailoredBullet b : e.bullets()) {
                        XWPFParagraph bp = doc.createParagraph();
                        bp.setIndentationLeft(360);
                        bp.setSpacingAfter(20);
                        run(bp, "• " + b.text(), 10.5, false, false);
                    }
                }
            }
            if (!education.isEmpty()) {
                docxHeading(doc, "Education");
                for (Education ed : education) run(doc.createParagraph(), educationLine(ed), 10.5, false, false);
            }
            doc.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public byte[] pdf(TailoredResume t, List<Education> education, Header header) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 54, 54, 48, 48);
        PdfWriter.getInstance(doc, out);
        doc.open();
        Font name = new Font(Font.HELVETICA, 18, Font.BOLD);
        Font heading = new Font(Font.HELVETICA, 12, Font.BOLD, new Color(0x23, 0x50, 0xD8));
        Font bold = new Font(Font.HELVETICA, 11, Font.BOLD);
        Font body = new Font(Font.HELVETICA, 10.5f);
        Font muted = new Font(Font.HELVETICA, 10, Font.ITALIC, Color.DARK_GRAY);

        if (notBlank(header.name())) doc.add(new Paragraph(header.name(), name));
        if (notBlank(header.contactLine())) doc.add(new Paragraph(header.contactLine(), muted));
        if (notBlank(t.headline())) doc.add(spaced(new Paragraph(t.headline(), bold), 4));
        if (notBlank(t.summary())) {
            doc.add(pdfHeading("Summary", heading));
            doc.add(new Paragraph(t.summary(), body));
        }
        if (!t.skills().isEmpty()) {
            doc.add(pdfHeading("Skills", heading));
            doc.add(new Paragraph(String.join(" · ", t.skills()), body));
        }
        if (!t.experiences().isEmpty()) {
            doc.add(pdfHeading("Experience", heading));
            for (TailoredExperience e : t.experiences()) {
                Paragraph role = new Paragraph();
                role.add(new Chunk(e.title() + " — " + e.company(), bold));
                role.add(new Chunk("   " + dates(e.startDate(), e.endDate()), muted));
                doc.add(spaced(role, 6));
                org.openpdf.text.List bullets = new org.openpdf.text.List(false, 12);
                bullets.setListSymbol(new Chunk("•  ", body));
                for (TailoredBullet b : e.bullets()) bullets.add(new ListItem(b.text(), body));
                doc.add(bullets);
            }
        }
        if (!education.isEmpty()) {
            doc.add(pdfHeading("Education", heading));
            for (Education ed : education) doc.add(new Paragraph(educationLine(ed), body));
        }
        doc.close();
        return out.toByteArray();
    }

    private static void docxHeading(XWPFDocument doc, String text) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingBefore(200);
        XWPFRun r = p.createRun();
        r.setText(text.toUpperCase());
        r.setBold(true);
        r.setFontSize(12);
        r.setColor("2350D8");
    }

    private static void run(XWPFParagraph p, String text, double size, boolean bold, boolean italic) {
        XWPFRun r = p.createRun();
        r.setText(text);
        r.setFontSize(size);
        r.setBold(bold);
        r.setItalic(italic);
        r.setFontFamily("Calibri");
    }

    private static Paragraph pdfHeading(String text, Font font) {
        return spaced(new Paragraph(text.toUpperCase(), font), 12);
    }

    private static Paragraph spaced(Paragraph p, float before) {
        p.setSpacingBefore(before);
        return p;
    }

    static String dates(String start, String end) {
        return start + " – " + (end.equalsIgnoreCase("present") ? "Present" : end);
    }

    static String educationLine(Education ed) {
        return Stream.of(ed.degree(), ed.field(), ed.institution(), ed.graduationYear())
                .filter(ResumeExporter::notBlank).collect(Collectors.joining(", "));
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
