package com.internhunt.internhunt.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts text from an uploaded resume (PDF or DOCX) and parses out contact
 * details + recognized skills.
 *
 * No AI/LLM calls — text extraction via Apache PDFBox / POI, then plain
 * regex for contact fields and the same offline SkillCatalog word-matcher
 * KeywordSkillExtractor uses for job descriptions. Deliberately conservative:
 * fields it isn't reasonably confident about (most commonly the person's
 * name, which has no reliable universal format) are left null rather than
 * guessed, so the caller can decide how to handle gaps instead of silently
 * getting wrong data.
 */
@Service
public class ResumeParsingService
{
    private static final long MAX_FILE_SIZE_BYTES = 5 * 1024 * 1024; // 5 MB

    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    // Matches Indian mobile numbers with optional +91/91 prefix, and generic
    // 10-digit numbers, tolerating spaces/hyphens between digit groups.
    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "(?:\\+91[\\s-]?|91[\\s-]?|0)?[6-9]\\d{2}[\\s-]?\\d{3}[\\s-]?\\d{4}\\b");

    private static final Pattern LINKEDIN_PATTERN = Pattern.compile(
            "(?i)(https?://)?(www\\.)?linkedin\\.com/in/[A-Za-z0-9\\-_%]+/?");

    private static final Pattern GITHUB_PATTERN = Pattern.compile(
            "(?i)(https?://)?(www\\.)?github\\.com/[A-Za-z0-9\\-_]+/?");

    public record ParsedResume(
            String name,
            String email,
            String phone,
            String githubUrl,
            String linkedinUrl,
            String fullText,
            List<ParsedSkill> skills
    ) {}

    public record ParsedSkill(String name, String category, int proficiency) {}

    /**
     * @throws IllegalArgumentException for unsupported file types, files
     *         over the size limit, or files that yield no extractable text
     *         (e.g. a scanned/image-only PDF with no text layer).
     */
    public ParsedResume parse(MultipartFile file)
    {
        if (file == null || file.isEmpty())
            throw new IllegalArgumentException("No file was uploaded.");

        if (file.getSize() > MAX_FILE_SIZE_BYTES)
            throw new IllegalArgumentException("File is too large (max 5 MB).");

        String filename = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        String text;

        try
        {
            if (filename.endsWith(".pdf"))
            {
                text = extractPdfText(file.getInputStream());
            }
            else if (filename.endsWith(".docx"))
            {
                text = extractDocxText(file.getInputStream());
            }
            else if (filename.endsWith(".doc"))
            {
                throw new IllegalArgumentException(
                        "Legacy .doc files aren't supported — please upload a .docx or .pdf resume.");
            }
            else
            {
                throw new IllegalArgumentException("Unsupported file type — please upload a .pdf or .docx resume.");
            }
        }
        catch (IOException e)
        {
            throw new IllegalArgumentException("Couldn't read the uploaded file: " + e.getMessage());
        }

        if (text == null || text.isBlank())
        {
            throw new IllegalArgumentException(
                    "No readable text found in this file — if it's a scanned/image resume, " +
                    "text can't be extracted without OCR, which isn't supported here.");
        }

        String name        = guessName(text);
        String email        = firstMatch(EMAIL_PATTERN, text);
        String phone         = firstMatch(PHONE_PATTERN, text);
        String linkedinUrl  = normalizeUrl(firstMatch(LINKEDIN_PATTERN, text));
        String githubUrl     = normalizeUrl(firstMatch(GITHUB_PATTERN, text));

        List<ParsedSkill> skills = SkillCatalog.match(text.toLowerCase()).stream()
                .map(skillName -> new ParsedSkill(
                        skillName,
                        SkillCatalog.categoryOf(skillName).name(),
                        2)) // default to "intermediate" — the resume lists it, but we can't
                            // reliably tell depth of expertise from keyword presence alone;
                            // the user can adjust proficiency after review.
                .sorted(Comparator.comparing(ParsedSkill::name))
                .toList();

        return new ParsedResume(name, email, phone, githubUrl, linkedinUrl, text, skills);
    }

    // ── Text extraction ──────────────────────────────────────────────────────

    private String extractPdfText(InputStream in) throws IOException
    {
        try (PDDocument doc = Loader.loadPDF(in.readAllBytes()))
        {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(doc);
        }
    }

    private String extractDocxText(InputStream in) throws IOException
    {
        try (XWPFDocument doc = new XWPFDocument(in))
        {
            StringBuilder sb = new StringBuilder();
            for (XWPFParagraph p : doc.getParagraphs())
            {
                sb.append(p.getText()).append('\n');
            }
            // Resumes frequently put skills/experience in table layouts —
            // paragraph-only extraction would silently miss that content.
            for (XWPFTable table : doc.getTables())
            {
                table.getRows().forEach(row ->
                        row.getTableCells().forEach(cell -> sb.append(cell.getText()).append(' ')));
                sb.append('\n');
            }
            return sb.toString();
        }
    }

    // ── Contact info parsing ─────────────────────────────────────────────────

    /**
     * Heuristic only: resumes conventionally lead with the candidate's name
     * as the first non-blank line, in plain text (no email/phone/URL
     * pattern, no bullet characters, short). This is a common convention,
     * not a guarantee — callers should treat this as a suggestion the user
     * can correct rather than a verified fact.
     */
    private String guessName(String text)
    {
        String[] lines = text.split("\\r?\\n");
        for (String raw : lines)
        {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.length() > 60) continue;
            if (EMAIL_PATTERN.matcher(line).find()) continue;
            if (PHONE_PATTERN.matcher(line).find()) continue;
            if (line.toLowerCase().contains("resume") || line.toLowerCase().contains("curriculum vitae")) continue;
            if (line.matches(".*[|@/].*")) continue; // likely a contact-info line, not a name
            // A plausible name: 2-5 words, each starting with a letter.
            String[] words = line.split("\\s+");
            if (words.length >= 1 && words.length <= 5
                    && Arrays.stream(words).allMatch(w -> w.length() > 0 && Character.isLetter(w.charAt(0))))
            {
                return line;
            }
            break; // first non-blank line didn't look like a name — don't keep scanning further down the doc
        }
        return null;
    }

    private String firstMatch(Pattern pattern, String text)
    {
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group().trim() : null;
    }

    private String normalizeUrl(String url)
    {
        if (url == null) return null;
        if (!url.toLowerCase().startsWith("http")) return "https://" + url;
        return url;
    }
}
