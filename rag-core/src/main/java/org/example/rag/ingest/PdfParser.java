package org.example.rag.ingest;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.example.rag.model.RagDocument;
import org.example.rag.model.SourceType;

import java.io.File;
import java.util.Map;

/**
 * Extracts raw textual data from local PDF files using the Apache PDFBox library.
 * This parser does not support OCR (Optical Character Recognition); scanned/image-only PDFs
 * would require external integrations such as Tesseract OCR.
 */
public class PdfParser implements Parser {

    @Override
    public RagDocument parse(String locator) throws Exception {
        File file = new File(locator);
        
        // Load the PDF file into an in-memory PDDocument representation
        try (PDDocument doc = Loader.loadPDF(file)) {
            // Instantiate PDFTextStripper to clean and extract sequential text streams
            PDFTextStripper stripper = new PDFTextStripper();
            // Sort lines by vertical position on the page to resolve column wrapping bugs
            stripper.setSortByPosition(true);
            
            // Extract raw text
            String text = stripper.getText(doc);
            
            // Formulate logical names and identifiers. Strip extensions.
            String title = file.getName().replaceFirst("\\.[^.]+$", "");
            String id = "pdf:" + title;
            
            // Map the last modified file timestamp as the document version representation
            String version = String.valueOf(file.lastModified());
            
            // Build the RagDocument complete with metadata tags
            return new RagDocument(id, title, file.getAbsolutePath(),
                    SourceType.PDF, text,
                    Map.of("source_type", "pdf", "doc_key", id, "version", version,
                           "pages", String.valueOf(doc.getNumberOfPages())));
        }
    }
}

