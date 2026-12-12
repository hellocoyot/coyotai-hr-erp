package com.company.hrerp.shared.document;

import java.util.*;
import java.util.regex.*;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;
import com.company.hrerp.shared.document.LetterDtos.*;

public final class LetterTemplateRules {
    private LetterTemplateRules() {}
    public static final Set<String> TYPES=Set.of("OFFER_LETTER","APPOINTMENT_LETTER","JOINING_LETTER","WELCOME_LETTER","CONFIRMATION_LETTER","PROMOTION_LETTER","TRANSFER_LETTER","SALARY_REVISION_LETTER","EXPERIENCE_CERTIFICATE","RELIEVING_LETTER","GENERAL_HR_LETTER");
    public static final List<String> VARIABLES=List.of("candidate.fullName","candidate.applicationCode","job.title","job.department","job.branch","company.legalName","company.address","offer.designation","offer.joiningDate","offer.issueDate","offer.expiryDate","offer.compensationSummary","offer.salaryComponents","offer.additionalTerms","offer.employmentTerms","signatory.name","signatory.designation");
    private static final Pattern VARIABLE=Pattern.compile("\\{\\{([a-zA-Z]+\\.[a-zA-Z]+)\\}\\}");
    public static void validate(Appearance a){
        for(String field:List.of(text(a.companyAddress()),text(a.header()),text(a.footer()),a.title(),a.body(),text(a.signature()),a.signatoryName(),a.signatoryDesignation())){
            if(field.codePoints().anyMatch(cp->Character.isISOControl(cp)&&cp!='\n'&&cp!='\r'&&cp!='\t'))throw new IllegalArgumentException("Control characters are not allowed in a letter.");
            Matcher m=VARIABLE.matcher(field);while(m.find())if(!VARIABLES.contains(m.group(1)))throw new IllegalArgumentException("Unsupported template variable: "+m.group(1));
            String stripped=m.replaceAll("");if(stripped.contains("{{")||stripped.contains("}}"))throw new IllegalArgumentException("Use complete approved {{variable.name}} placeholders.");
        }
        // Signature/branding identifiers must be literal, not self-referential placeholders.
        if(a.signatoryName().contains("{{")||a.signatoryDesignation().contains("{{")||text(a.companyAddress()).contains("{{"))throw new IllegalArgumentException("Signatory and company address must be literal approved details.");
        logo(a.logoBase64());
    }
    public static String render(String source,Map<String,String> context){
        Matcher matcher=VARIABLE.matcher(text(source));StringBuilder out=new StringBuilder();
        while(matcher.find()){
            String key=matcher.group(1);if(!VARIABLES.contains(key)||!context.containsKey(key))throw new IllegalArgumentException("Missing approved letter variable: "+key);
            matcher.appendReplacement(out,Matcher.quoteReplacement(context.get(key)));
        }matcher.appendTail(out);if(out.length()>40000)throw new IllegalArgumentException("Rendered letter exceeds its limit.");return out.toString();
    }
    public static byte[] logo(String encoded){
        if(encoded==null||encoded.isBlank())return null;
        try{
            if(encoded.length()>200000)throw new IllegalArgumentException("Use a PNG logo smaller than 150 KB.");
            byte[] input=Base64.getDecoder().decode(encoded);byte[] signature={(byte)137,80,78,71,13,10,26,10};
            if(input.length<24||!Arrays.equals(Arrays.copyOf(input,8),signature))throw new IllegalArgumentException("Branding logo must be a PNG image.");
            // Inspect dimensions before decoding; bound decompression and remove supplied image metadata.
            try(var stream=ImageIO.createImageInputStream(new ByteArrayInputStream(input))){
                var readers=ImageIO.getImageReaders(stream);if(!readers.hasNext())throw new IllegalArgumentException("Unreadable PNG logo.");var reader=readers.next();
                try{reader.setInput(stream);int w=reader.getWidth(0),h=reader.getHeight(0);if(w<1||h<1||w>1600||h>1600||(long)w*h>1000000)throw new IllegalArgumentException("Logo dimensions must be bounded to one megapixel and 1600 pixels per side.");BufferedImage image=reader.read(0);var output=new ByteArrayOutputStream();ImageIO.write(image,"png",output);return output.toByteArray();}finally{reader.dispose();}
            }
        }catch(IOException|IllegalArgumentException ex){throw new IllegalArgumentException("Invalid branding logo: "+ex.getMessage(),ex);}
    }
    public static String text(String text){return text==null?"":text;}
}
