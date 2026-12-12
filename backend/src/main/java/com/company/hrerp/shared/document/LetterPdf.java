package com.company.hrerp.shared.document;

import java.io.*;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.*;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import com.company.hrerp.shared.document.LetterDtos.Appearance;

/** Literal text/approved placeholders only. No HTML, external images, scripts or network font loading. */
public final class LetterPdf {
    private LetterPdf() {}
    public static byte[] render(Appearance appearance,Map<String,String> context,boolean preview){
        LetterTemplateRules.validate(appearance);
        try(var document=new PDDocument();var bytes=new ByteArrayOutputStream();var fontStream=LetterPdf.class.getResourceAsStream("/fonts/DejaVuSans.ttf")){
            if(fontStream==null)throw new IllegalStateException("Bundled letter font is missing.");
            var font=PDType0Font.load(document,fontStream,true);
            try(var writer=new Layout(document,font,appearance,context,preview)){
                writer.newPage();writer.paragraph(LetterTemplateRules.render(appearance.title(),context),17);writer.gap(12);
                for(String line:LetterTemplateRules.render(appearance.body(),context).replace("\r","").split("\n",-1)){
                    if(line.equals("[PAGE_BREAK]")){writer.newPage();continue;}
                    if(line.startsWith("# "))writer.paragraph(line.substring(2),appearance.fontSize()+3);
                    else writer.paragraph(line,appearance.fontSize());
                }
                writer.ensure(100);writer.gap(20);writer.paragraph(LetterTemplateRules.render(appearance.signature(),context),appearance.fontSize());
                writer.paragraph(context.get("signatory.name"),appearance.fontSize());writer.paragraph(context.get("signatory.designation"),appearance.fontSize());
            }
            document.getDocumentInformation().setTitle(LetterTemplateRules.render(appearance.title(),context));
            document.getDocumentInformation().setAuthor(context.get("company.legalName"));document.save(bytes);
            if(bytes.size()>2097152)throw new IllegalArgumentException("Generated letter exceeds the two-megabyte limit.");return bytes.toByteArray();
        }catch(IOException ex){throw new IllegalStateException("Letter PDF generation failed",ex);}catch(IllegalArgumentException ex){throw new IllegalArgumentException("Letter cannot be rendered safely. Check font coverage, text and branding: "+ex.getMessage(),ex);}
    }
    private static final class Layout implements AutoCloseable {
        final PDDocument document;final PDFont font;final Appearance appearance;final Map<String,String> context;final boolean preview;
        PDPageContentStream content;float y;int page;
        Layout(PDDocument d,PDFont f,Appearance a,Map<String,String> c,boolean p){document=d;font=f;appearance=a;context=c;preview=p;}
        void newPage()throws IOException{
            if(++page>35)throw new IllegalArgumentException("Letter exceeds 35 pages.");if(content!=null)content.close();
            var sheet=new PDPage(PDRectangle.A4);document.addPage(sheet);content=new PDPageContentStream(document,sheet);y=775;
            byte[] logo=LetterTemplateRules.logo(appearance.logoBase64());
            if(logo!=null){var image=PDImageXObject.createFromByteArray(document,logo,"tenant-brand");float scale=Math.min(100f/image.getWidth(),42f/image.getHeight());content.drawImage(image,48,783,image.getWidth()*scale,image.getHeight()*scale);y=760;}
            String header=LetterTemplateRules.render(appearance.header(),context);var headerLines=PdfText.wrap(header,font,9,495);if(headerLines.size()>3)throw new IllegalArgumentException("Header must fit three lines.");for(String line:headerLines){text(line,48,y,9);y-=13;}y-=15;
            int footerLine=0;for(String line:PdfText.wrap(LetterTemplateRules.render(appearance.footer(),context),font,8,435)){if(++footerLine>3)throw new IllegalArgumentException("Footer must fit three lines.");text(line,48,45-(footerLine-1)*11,8);}
            text("Page "+page,500,30,8);if(preview)text("PREVIEW - NOT ISSUED",380,815,8);
        }
        void text(String text,float x,float baseline,int size)throws IOException{for(int cp:text.codePoints().toArray()){var script=Character.UnicodeScript.of(cp);if(!Set.of(Character.UnicodeScript.COMMON,Character.UnicodeScript.INHERITED,Character.UnicodeScript.LATIN,Character.UnicodeScript.GREEK,Character.UnicodeScript.CYRILLIC).contains(script))throw new IllegalArgumentException("This script requires a configured font/shaping renderer before issuance.");}content.beginText();content.setFont(font,size);content.newLineAtOffset(x,baseline);content.showText(text);content.endText();}
        void ensure(float height)throws IOException{if(y-height<85)newPage();}
        void gap(float gap)throws IOException{ensure(gap);y-=gap;}
        void paragraph(String value,int size)throws IOException{var lines=PdfText.wrap(LetterTemplateRules.text(value).replace('\t',' '),font,size,499);if(lines.isEmpty()){gap(appearance.paragraphSpacing()+size);return;}for(String line:lines){ensure(size+5);text(line,48,y,size);y-=size+5;}gap(appearance.paragraphSpacing());}
        public void close()throws IOException{if(content!=null)content.close();}
    }
}
