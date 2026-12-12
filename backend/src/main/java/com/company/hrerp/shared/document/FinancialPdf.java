package com.company.hrerp.shared.document;

import java.io.*;
import java.time.Instant;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.*;

/** Private generated statement renderer. Text is never interpreted as HTML or code. */
public final class FinancialPdf {
    private FinancialPdf() {}
    public record Row(String label,String amount) {}
    public record Statement(String title,String organization,String employee,String employeeCode,String period,String currency,
        List<String> facts,List<Row> rows,List<Row> totals,Instant generatedAt) {}
    public static byte[] render(Statement statement) {
        try(PDDocument document=new PDDocument();ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            Writer writer=new Writer(document,statement);
            try(writer){writer.header();for(String fact:statement.facts())writer.paragraph(fact,10);writer.gap(14);writer.tableHeading();for(Row row:statement.rows())writer.row(row,false);writer.gap(12);for(Row total:statement.totals())writer.row(total,true);writer.gap(18);writer.paragraph("Generated from finalized payroll. Amounts are in "+statement.currency()+".",9);writer.paragraph("Generated "+statement.generatedAt().toString(),8);}
            document.getDocumentInformation().setTitle(statement.title());document.getDocumentInformation().setAuthor(statement.organization());document.save(bytes);return bytes.toByteArray();
        }catch(IOException ex){throw new IllegalStateException("PDF generation failed",ex);}catch(IllegalArgumentException ex){throw new IllegalArgumentException("The current payslip font cannot render one of the supplied characters. Configure an appropriate embedded-font template before generating this payslip.",ex);}
    }
    private static final class Writer implements AutoCloseable {
        private final PDDocument document;private final Statement statement;private final PDFont regular=new PDType1Font(Standard14Fonts.FontName.HELVETICA),bold=new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        private PDPageContentStream content;private float y;private int page;
        Writer(PDDocument document,Statement statement){this.document=document;this.statement=statement;}
        void header()throws IOException{newPage();paragraph(statement.organization(),19);paragraph(statement.title(),14);paragraph(statement.period(),11);gap(12);paragraph(statement.employee()+" | "+statement.employeeCode(),12);gap(8);}
        private void newPage()throws IOException{if(content!=null)content.close();PDPage sheet=new PDPage(PDRectangle.A4);document.addPage(sheet);content=new PDPageContentStream(document,sheet);y=790;page++;content.setNonStrokingColor(35/255f,75/255f,80/255f);text("PAYROLL STATEMENT",48,817,8,bold);text("Page "+page,498,30,8,regular);content.setNonStrokingColor(0.12f,0.16f,0.18f);}
        private void space(float height)throws IOException{if(y-height<55){newPage();paragraph(statement.organization()+" | "+statement.employeeCode(),10);gap(10);}}
        private void text(String text,float x,float baseline,int size,PDFont font)throws IOException{content.beginText();content.setFont(font,size);content.newLineAtOffset(x,baseline);content.showText(text);content.endText();}
        void gap(float amount)throws IOException{space(amount);y-=amount;}
        void paragraph(String value,int size)throws IOException{for(String line:wrap(value,regular,size,499)){space(size+6);text(line,48,y,size,regular);y-=size+6;}}
        void tableHeading()throws IOException{space(25);text("COMPONENT",48,y,9,bold);text("AMOUNT ("+statement.currency()+")",420,y,9,bold);y-=10;content.setStrokingColor(0.65f);content.moveTo(48,y);content.lineTo(547,y);content.stroke();y-=18;}
        void row(Row row,boolean total)throws IOException{PDFont font=total?bold:regular;List<String> lines=wrap(row.label(),font,10,350);space(lines.size()*15+8);float start=y;for(String line:lines){text(line,48,y,10,font);y-=15;}float width=font.getStringWidth(row.amount())*10/1000f;text(row.amount(),547-width,start,10,font);y-=5;}
        private List<String> wrap(String value,PDFont font,int size,float width)throws IOException{return PdfText.wrap(value,font,size,width);}
        @Override public void close()throws IOException{if(content!=null)content.close();}
    }
}
