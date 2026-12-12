package com.company.hrerp.shared.export;

/** RFC-style quoting plus spreadsheet formula neutralization for user-controlled text. */
public final class Csv {
    private Csv() {}
    public static String cell(String value){String text=value==null?"":value;if(!text.isEmpty()&&"=+-@\t\r\n".indexOf(text.charAt(0))>=0)text="'"+text;return "\""+text.replace("\"","\"\"")+"\"";}
}
