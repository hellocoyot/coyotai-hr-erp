package com.company.hrerp.shared.document;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.*;

/** Bounded passive PDFs only. This is structural validation, not antivirus certification. */
public final class PdfUploadValidation {
    private PdfUploadValidation() {}
    private static final Set<String> BLOCKED=Set.of("JS","JavaScript","AA","OpenAction","EmbeddedFiles","EF","Launch","XFA","RichMediaContent","RichMediaSettings","AcroForm","Collection","URI","GoToR","SubmitForm","ImportData");
    public static void validate(String filename,byte[] bytes){
        if(filename==null||!filename.matches("[A-Za-z0-9][A-Za-z0-9 _().-]{0,179}\\.pdf")||filename.contains(".."))throw new IllegalArgumentException("Use a simple PDF filename without paths.");
        if(bytes.length<8||bytes.length>2097152||!new String(bytes,0,5,StandardCharsets.US_ASCII).equals("%PDF-"))throw new IllegalArgumentException("Use a valid PDF of at most two megabytes.");
        try(var document=Loader.loadPDF(bytes)){
            if(document.isEncrypted()||document.getNumberOfPages()<1||document.getNumberOfPages()>100)throw new IllegalArgumentException("Use an unencrypted PDF with 1–100 pages.");
            Set<COSBase> seen=Collections.newSetFromMap(new IdentityHashMap<>());Deque<COSBase> pending=new ArrayDeque<>();pending.add(document.getDocument().getTrailer());int inspected=0;
            while(!pending.isEmpty()){
                COSBase node=pending.removeFirst();if(!seen.add(node))continue;if(++inspected>100000)throw new IllegalArgumentException("The PDF is too complex.");
                if(node instanceof COSObject object){COSBase value=object.getObject();if(value!=null)pending.add(value);}
                else if(node instanceof COSDictionary dictionary){for(COSName key:dictionary.keySet()){if(BLOCKED.contains(key.getName()))throw new IllegalArgumentException("PDF scripts, forms, attachments and external actions are not accepted.");COSBase value=dictionary.getItem(key);if(value!=null)pending.add(value);}}
                else if(node instanceof COSArray array){for(COSBase value:array)if(value!=null)pending.add(value);}
                else if(node instanceof COSName name && BLOCKED.contains(name.getName()))throw new IllegalArgumentException("Active PDF actions are not accepted.");
            }
        }catch(IOException ex){throw new IllegalArgumentException("The file could not be validated as an unencrypted PDF.");}
    }
}
