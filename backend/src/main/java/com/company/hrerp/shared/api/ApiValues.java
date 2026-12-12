package com.company.hrerp.shared.api;

import java.util.*;

/** Keep explicitly projected JDBC map responses consistent with typed java.time DTOs. */
public final class ApiValues {
    private ApiValues() {}
    public static Map<String,Object> dates(Map<String,Object> source){
        Map<String,Object> result=new LinkedHashMap<>();source.forEach((key,value)->{
            Object normalized=value;
            if(value instanceof java.sql.Date date)normalized=date.toLocalDate();
            else if(value instanceof java.sql.Timestamp timestamp)normalized=timestamp.toInstant();
            else if(value instanceof java.sql.Time time)normalized=time.toLocalTime();
            else if(value instanceof java.util.Date date)normalized=date.toInstant();
            result.put(key,normalized);
        });return result;
    }
    public static List<Map<String,Object>> rows(List<Map<String,Object>> source){return source.stream().map(ApiValues::dates).toList();}
}
