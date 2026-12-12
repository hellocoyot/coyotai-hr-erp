package com.company.hrerp;

import com.company.hrerp.shared.document.*;
import com.company.hrerp.shared.document.LetterDtos.*;
import java.util.*;
import java.nio.file.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.rendering.PDFRenderer;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class LetterPdfTest {
    private Appearance appearance(String body){return new Appearance("Synthetic company address",null,"{{company.legalName}}","Private HR document","Offer letter",body,"For {{company.legalName}}","Synthetic Signatory","HR Director",11,6);}
    private Map<String,String> values(){var context=new HashMap<String,String>();for(String key:LetterTemplateRules.VARIABLES)context.put(key,"Synthetic value");context.put("candidate.fullName","Zoë García / Δοκιμή / Тест");context.put("company.legalName","Synthetic Academy");context.put("signatory.name","Synthetic Signatory");context.put("signatory.designation","HR Director");return context;}
    @Test void approvedVariablesAreLiteralAndCannotResolveUnknownData(){
        assertThatThrownBy(()->LetterTemplateRules.validate(appearance("{{employee.bankAccount}}"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Unsupported");
        assertThatThrownBy(()->LetterTemplateRules.validate(appearance("{{candidate.fullName}"))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("complete approved");
        assertThat(LetterTemplateRules.render("Hello {{candidate.fullName}}",Map.of("candidate.fullName","${database.query()} {{unknown}}"))).isEqualTo("Hello ${database.query()} {{unknown}}");
    }
    @Test void brandedUnicodePreviewProducesInspectableA4Pdf()throws Exception{
        byte[] bytes=LetterPdf.render(appearance("Dear {{candidate.fullName}},\n# Appointment terms\nSalary: {{offer.compensationSummary}}\nThis is synthetic data, not an issued offer."),values(),true);
        try(var pdf=Loader.loadPDF(bytes)){
            assertThat(pdf.getPage(0).getMediaBox().getWidth()).isEqualTo(org.apache.pdfbox.pdmodel.common.PDRectangle.A4.getWidth());
            assertThat(new PDFTextStripper().getText(pdf)).contains("Zoë García","Δοκιμή","Тест","PREVIEW - NOT ISSUED","Synthetic Signatory");
            assertThat(pdf.getPage(0).getResources().getFontNames()).allSatisfy(name->{try{assertThat(pdf.getPage(0).getResources().getFont(name).isEmbedded()).isTrue();}catch(Exception e){throw new RuntimeException(e);}});
            Files.write(Path.of("target/hiring-letter-preview.pdf"),bytes);ImageIO.write(new PDFRenderer(pdf).renderImageWithDPI(0,110),"png",Path.of("target/hiring-letter-preview.png").toFile());
        }
    }
    @Test void longLettersAndExplicitBreaksRetainLastParagraphAndSignature()throws Exception{
        String body="First page\n[PAGE_BREAK]\n"+("Long synthetic sentence demonstrating a controlled document layout. ".repeat(8)+"\n").repeat(65)+"FINAL CLAUSE";
        try(var pdf=Loader.loadPDF(LetterPdf.render(appearance(body),values(),false))){assertThat(pdf.getNumberOfPages()).isGreaterThan(2);assertThat(new PDFTextStripper().getText(pdf)).contains("FINAL CLAUSE","Synthetic Signatory").doesNotContain("PREVIEW - NOT ISSUED");}
    }
    @Test void invalidOrExcessiveBrandingIsRejectedBeforeImageDecode(){
        assertThatThrownBy(()->LetterTemplateRules.logo(Base64.getEncoder().encodeToString("<svg onload=alert(1)>".getBytes()))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("PNG");
        assertThatThrownBy(()->LetterTemplateRules.logo("A".repeat(200001))).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void unsupportedGlyphFailsInsteadOfIssuingCorruptText(){assertThatThrownBy(()->LetterPdf.render(appearance("Unsupported \u4e2d\u6587"),values(),false)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("font coverage");}
}
