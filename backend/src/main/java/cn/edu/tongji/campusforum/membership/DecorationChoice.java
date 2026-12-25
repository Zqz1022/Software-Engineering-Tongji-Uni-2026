package cn.edu.tongji.campusforum.membership;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.regex.Pattern;

record DecorationChoice(String decorationCode) {
    private static final Pattern CODE = Pattern.compile("^[a-z0-9][a-z0-9-]{0,39}$");

    @JsonCreator
    static DecorationChoice read(
            @JsonProperty(value = "decorationCode", required = true) String decorationCode) {
        if (decorationCode != null && !CODE.matcher(decorationCode).matches()) {
            throw new IllegalArgumentException("Invalid decoration code");
        }
        return new DecorationChoice(decorationCode);
    }
}
