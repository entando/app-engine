package org.entando.entando.web.health;

import java.util.LinkedHashMap;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class ReadinessDto {

    private Map<String, Boolean> checks = new LinkedHashMap<>();

}
