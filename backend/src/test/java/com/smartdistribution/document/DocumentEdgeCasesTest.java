package com.smartdistribution.document;

import com.lowagie.text.Element;
import com.lowagie.text.pdf.PdfPCell;
import com.smartdistribution.document.entity.DocumentFile;
import com.smartdistribution.document.entity.DocumentType;
import com.smartdistribution.document.pdf.PdfRenderer;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 正式文件的例外情況：產生 PDF 中途失敗、空白的表格欄位、重複作廢
 */
class DocumentEdgeCasesTest {

    private final PdfRenderer renderer = new PdfRenderer();

    @Test
    void failureWhileWritingContentIsReported() {
        assertThatThrownBy(() -> renderer.render(document -> {
            throw new IllegalArgumentException("內容有誤");
        }))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("產生 PDF 失敗")
                .hasCauseInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void documentClosedByTheContentIsNotClosedAgain() {
        byte[] pdf = renderer.render(document -> {
            document.add(renderer.paragraph("出貨單", renderer.font(12)));
            document.close();
        });

        assertThat(pdf).isNotEmpty();
    }

    @Test
    void missingCellTextIsPrintedAsEmpty() {
        PdfPCell cell = renderer.cell(null, renderer.font(10), Element.ALIGN_LEFT);

        assertThat(cell.getPhrase().getContent()).isEmpty();
    }

    @Test
    void documentCanOnlyBeVoidedOnce() {
        DocumentFile file = new DocumentFile(
                DocumentType.PURCHASE_ORDER, 1L, "PO-000001", "purchase-orders/2026/PO-000001.pdf", 100L, "hash", 1L);
        Instant now = Instant.parse("2026-12-14T00:00:00Z");

        file.voidDocument(1L, "供應商停產", now);
        assertThat(file.isVoided()).isTrue();

        assertThatThrownBy(() -> file.voidDocument(1L, "再作廢一次", now))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PO-000001");
    }
}
