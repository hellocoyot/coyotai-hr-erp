package com.company.hrerp.payroll;

import java.math.*;
import java.util.*;
import java.util.function.Function;

/** Bounded arithmetic grammar. No runtime interpreter, reflection, calls or scripts. */
public final class DecimalFormula {
    private static final MathContext MC = new MathContext(24, RoundingMode.HALF_EVEN);
    private final String source;
    private int at, tokens, depth;
    private final Set<String> references = new LinkedHashSet<>();
    private final Function<String,BigDecimal> values;
    private DecimalFormula(String source,Function<String,BigDecimal> values) {
        if(source==null||source.isBlank()||source.length()>500) throw new IllegalArgumentException("Formula must contain 1–500 characters.");
        this.source=source;this.values=values;
    }
    public static Set<String> references(String source) {
        DecimalFormula p=new DecimalFormula(source,null);p.parse();return Set.copyOf(p.references);
    }
    public static BigDecimal evaluate(String source,Function<String,BigDecimal> values) {
        return new DecimalFormula(source,Objects.requireNonNull(values)).parse();
    }
    private BigDecimal parse(){BigDecimal result=expression();space();if(at!=source.length())throw error("Unexpected symbol");return result;}
    private BigDecimal expression(){BigDecimal x=term();while(true){if(take('+'))x=bounded(x.add(term(),MC));else if(take('-'))x=bounded(x.subtract(term(),MC));else return x;}}
    private BigDecimal term(){BigDecimal x=atom();while(true){if(take('*'))x=bounded(x.multiply(atom(),MC));else if(take('/')){BigDecimal d=atom();if(values!=null&&d.signum()==0)throw error("Division by zero");x=values==null?BigDecimal.ONE:bounded(x.divide(d,MC));}else return x;}}
    private BigDecimal atom(){
        if(++tokens>150||++depth>24)throw error("Formula complexity limit exceeded");
        try {
            if(take('+'))return atom();if(take('-'))return atom().negate();
            if(take('(')){BigDecimal v=expression();if(!take(')'))throw error("Closing parenthesis required");return v;}
            space();int start=at;
            if(at<source.length()&&source.charAt(at)>='A'&&source.charAt(at)<='Z'){
                while(at<source.length()&&(source.charAt(at)>='A'&&source.charAt(at)<='Z'||Character.isDigit(source.charAt(at))||source.charAt(at)=='_'))at++;
                String key=source.substring(start,at);if(key.length()>40)throw error("Component code too long");references.add(key);
                if(values==null)return BigDecimal.ONE;BigDecimal value=values.apply(key);if(value==null)throw error("Unknown component "+key);return bounded(value);
            }
            while(at<source.length()&&(Character.isDigit(source.charAt(at))||source.charAt(at)=='.'))at++;
            if(start==at||at-start>24)throw error("Decimal amount or component code required");
            try{BigDecimal v=new BigDecimal(source.substring(start,at));if(v.scale()>12)throw error("Literal precision exceeds 12 decimal places");return bounded(v);}catch(NumberFormatException e){throw error("Invalid decimal literal");}
        } finally {depth--;}
    }
    private boolean take(char ch){space();if(at<source.length()&&source.charAt(at)==ch){at++;return true;}return false;}
    private void space(){while(at<source.length()&&Character.isWhitespace(source.charAt(at)))at++;}
    private BigDecimal bounded(BigDecimal x){if(x.abs().compareTo(new BigDecimal("999999999999999"))>0)throw error("Calculation amount exceeds limit");return x;}
    private IllegalArgumentException error(String reason){return new IllegalArgumentException(reason+" at character "+(at+1)+".");}
}
