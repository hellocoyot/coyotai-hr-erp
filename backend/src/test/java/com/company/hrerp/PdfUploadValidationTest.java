package com.company.hrerp;

import com.company.hrerp.shared.document.PdfUploadValidation;
import java.io.ByteArrayOutputStream;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PdfUploadValidationTest {
    private byte[] pdf(boolean script)throws Exception{try(var pdf=new PDDocument();var out=new ByteArrayOutputStream()){pdf.addPage(new PDPage());if(script)pdf.getDocumentCatalog().setOpenAction(new PDActionJavaScript("app.alert('blocked')"));pdf.save(out);return out.toByteArray();}}
    @Test void acceptsPassivePdf()throws Exception{assertThatCode(()->PdfUploadValidation.validate("Resume.pdf",pdf(false))).doesNotThrowAnyException();}
    @Test void rejectsScriptedPdf()throws Exception{assertThatThrownBy(()->PdfUploadValidation.validate("Resume.pdf",pdf(true))).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not accepted");}
    @Test void rejectsFakePdfAndPathFilename()throws Exception{assertThatThrownBy(()->PdfUploadValidation.validate("Resume.pdf","%PDF-invalid".getBytes())).isInstanceOf(IllegalArgumentException.class);assertThatThrownBy(()->PdfUploadValidation.validate("../Resume.pdf",pdf(false))).isInstanceOf(IllegalArgumentException.class);}
    @Test void rejectsOversizedPdf(){assertThatThrownBy(()->PdfUploadValidation.validate("Resume.pdf",new byte[2097153])).isInstanceOf(IllegalArgumentException.class);}
}
