package com.tracker.finance.modules.budget.domain;
import com.fasterxml.jackson.annotation.*;
import com.tracker.finance.shared.errors.PlatformException;
import tools.jackson.databind.JsonNode;
public record ThresholdPercent(int value) {
    public ThresholdPercent { if(value<1||value>100)throw PlatformException.invalid("INVALID_THRESHOLD"); }
    @JsonCreator(mode=JsonCreator.Mode.DELEGATING) public static ThresholdPercent fromJson(JsonNode node){if(!node.isIntegralNumber()||!node.canConvertToInt())throw PlatformException.invalid("INVALID_THRESHOLD");return new ThresholdPercent(node.intValue());}
    @JsonValue public int value(){return value;}
}
