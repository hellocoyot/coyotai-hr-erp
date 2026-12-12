package com.company.hrerp.shared.document;

import java.io.IOException;
import java.util.*;
import org.apache.pdfbox.pdmodel.font.PDFont;

/** Shared bounded, code-point-safe wrapping for private payroll and HR PDFs. */
public final class PdfText {
    private PdfText() {}
    public static List<String> wrap(String value,PDFont font,int size,float width)throws IOException {
        List<String> lines=new ArrayList<>();StringBuilder line=new StringBuilder();
        for(int cp:java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFC).replace('\r',' ').replace('\n',' ').codePoints().toArray()){
            String character=new String(Character.toChars(cp));String next=line+character;
            if(font.getStringWidth(next)*size/1000f>width&&!line.isEmpty()){lines.add(line.toString());line.setLength(0);}
            line.append(character);
        }
        if(!line.isEmpty())lines.add(line.toString());return lines;
    }
}
