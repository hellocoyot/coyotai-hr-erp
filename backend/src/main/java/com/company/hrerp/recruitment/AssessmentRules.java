package com.company.hrerp.recruitment;
import com.company.hrerp.recruitment.AssessmentDtos.*;
import java.math.BigDecimal;
import java.util.*;
public final class AssessmentRules {
    private AssessmentRules() {}
    public static void validate(Template template){
        if(template.passingMarks().compareTo(template.totalMarks())>0)throw new IllegalArgumentException("Passing marks cannot exceed total marks.");Set<String> codes=new HashSet<>();BigDecimal total=BigDecimal.ZERO;
        for(Criterion c:template.criteria()){if(!codes.add(c.code()))throw new IllegalArgumentException("Assessment criterion codes must be unique.");if(c.maximum().signum()<=0)throw new IllegalArgumentException("Every criterion must have positive available marks.");total=total.add(c.maximum());}
        if(total.compareTo(template.totalMarks())!=0)throw new IllegalArgumentException("Criterion maximum marks must sum exactly to total marks.");
    }
    public static BigDecimal score(Template template,Result result){validate(template);if(!result.marks().keySet().equals(new HashSet<>(template.criteria().stream().map(Criterion::code).toList())))throw new IllegalArgumentException("Submit exactly the frozen assessment criteria.");BigDecimal total=BigDecimal.ZERO;
        for(Criterion c:template.criteria()){Mark mark=result.marks().get(c.code());if(mark.value().signum()<0||mark.value().compareTo(c.maximum())>0)throw new IllegalArgumentException("A criterion mark is outside its configured range.");if(c.commentRequired()&&mark.comment().isBlank())throw new IllegalArgumentException("Required criterion evidence is missing.");total=total.add(mark.value());}return total.setScale(2);
    }
}
