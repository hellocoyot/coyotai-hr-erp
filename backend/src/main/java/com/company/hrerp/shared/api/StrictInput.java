package com.company.hrerp.shared.api;

import com.fasterxml.jackson.annotation.JsonAnySetter;

/** Reject unsupported policy properties rather than silently accepting disabled rules. */
public interface StrictInput {
    @JsonAnySetter default void unknown(String key,Object value){throw new IllegalArgumentException("Unsupported configuration property: "+key);}
}
