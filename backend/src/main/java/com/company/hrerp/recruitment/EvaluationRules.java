package com.company.hrerp.recruitment;

import java.math.*;
import java.time.*;
import java.util.*;
import com.company.hrerp.recruitment.InterviewDtos.*;

public final class EvaluationRules {
    private EvaluationRules() {}
    public static void validate(Scorecard card){
        if(card.maximum().compareTo(card.minimum())<=0)throw new IllegalArgumentException("Scorecard maximum must exceed its minimum.");
        Set<String> codes=new HashSet<>();for(Criterion c:card.criteria()){if(!codes.add(c.code()))throw new IllegalArgumentException("Scorecard criterion codes must be unique.");if(c.weight().signum()<=0)throw new IllegalArgumentException("Every criterion weight must be positive.");if(!card.weighted()&&c.weight().compareTo(BigDecimal.ONE)!=0)throw new IllegalArgumentException("Unweighted scorecards must use unit weights.");}
        if(new HashSet<>(card.recommendations()).size()!=card.recommendations().size()||card.recommendations().stream().anyMatch(v->!v.equals(v.trim())))throw new IllegalArgumentException("Recommendations must be unique and have no outer spaces.");
    }
    public static BigDecimal score(Scorecard card,Evaluation evaluation){validate(card);Set<String> codes=new HashSet<>(card.criteria().stream().map(Criterion::code).toList());if(!evaluation.ratings().keySet().equals(codes))throw new IllegalArgumentException("Submit exactly the criteria in the frozen scorecard.");if(!card.recommendations().contains(evaluation.recommendation()))throw new IllegalArgumentException("Choose a configured recommendation.");if(card.overallCommentRequired()&&evaluation.feedback().isBlank())throw new IllegalArgumentException("Overall feedback is required.");
        BigDecimal sum=BigDecimal.ZERO,weights=BigDecimal.ZERO;for(Criterion c:card.criteria()){Rating rating=evaluation.ratings().get(c.code());if(rating.value().compareTo(card.minimum())<0||rating.value().compareTo(card.maximum())>0)throw new IllegalArgumentException("A rating is outside the configured scale.");if(c.commentRequired()&&rating.comment().isBlank())throw new IllegalArgumentException("Required criterion comments are missing.");BigDecimal weight=card.weighted()?c.weight():BigDecimal.ONE;sum=sum.add(rating.value().multiply(weight));weights=weights.add(weight);}return sum.divide(weights,4,RoundingMode.HALF_UP);
    }
    public record Window(Instant start,Instant end) {}
    public static Window window(LocalDateTime start,LocalDateTime end,String zoneName){
        ZoneId zone;try{zone=ZoneId.of(zoneName);}catch(DateTimeException ex){throw new IllegalArgumentException("Use a recognized IANA time zone.");}
        var starts=zone.getRules().getValidOffsets(start);var ends=zone.getRules().getValidOffsets(end);if(starts.size()!=1||ends.size()!=1)throw new IllegalArgumentException("Interview times must not fall in a daylight-saving gap or ambiguous repeated hour.");Instant from=start.toInstant(starts.getFirst()),to=end.toInstant(ends.getFirst());if(!to.isAfter(from)||Duration.between(from,to).compareTo(Duration.ofHours(8))>0)throw new IllegalArgumentException("Interview duration must be positive and at most eight hours.");return new Window(from,to);
    }
}
