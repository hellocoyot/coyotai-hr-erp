package com.company.hrerp;

import com.company.hrerp.shared.document.FinancialPdf;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class FinancialPdfTest {
    private FinancialPdf.Statement statement(String name,List<FinancialPdf.Row> rows){return new FinancialPdf.Statement("Salary payslip","Synthetic Payroll Academy",name,"QA0001","2026-10-01 to 2026-10-31","INR",List.of("Eligible days: 17 | Payable days: 17","Unpaid days: 0"),rows,List.of(new FinancialPdf.Row("Gross earnings","16451.61"),new FinancialPdf.Row("Employee deductions","0.00"),new FinancialPdf.Row("Net pay","16451.61")),Instant.parse("2026-11-01T12:00:00Z"));}
    @Test void renderedPayslipRetainsSnapshotAmountsAndProducesReviewArtifact()throws Exception{
        byte[] bytes=FinancialPdf.render(statement("Synthetic Employee",List.of(new FinancialPdf.Row("Monthly salary (earning)","16451.61"))));
        try(var pdf=Loader.loadPDF(bytes)){assertThat(pdf.getNumberOfPages()).isEqualTo(1);assertThat(new PDFTextStripper().getText(pdf)).contains("Synthetic Employee","16451.61","Net pay","Payable days: 17");Path target=Path.of(System.getProperty("basedir","backend")).resolve("target");Files.createDirectories(target);Files.write(target.resolve("phase4-payslip-preview.pdf"),bytes);ImageIO.write(new PDFRenderer(pdf).renderImageWithDPI(0,120),"png",target.resolve("phase4-payslip-preview.png").toFile());}
    }
    @Test void longStatementsWrapAcrossPagesWithoutDroppingLastComponent()throws Exception{
        List<FinancialPdf.Row> rows=new ArrayList<>();for(int i=0;i<100;i++)rows.add(new FinancialPdf.Row("Detailed component "+i+" "+"with a long descriptive label ".repeat(5),"100.00"));
        try(var pdf=Loader.loadPDF(FinancialPdf.render(statement("Long Label Employee",rows)))){assertThat(pdf.getNumberOfPages()).isGreaterThan(1);assertThat(new PDFTextStripper().getText(pdf)).contains("Detailed component 99","Net pay");}
    }
    @Test void unsupportedFontCharactersFailExplicitlyInsteadOfCorruptingNames(){assertThatThrownBy(()->FinancialPdf.render(statement("Test \u4e2d\u6587",List.of()))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("font cannot render");}
}
