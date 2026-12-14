package cn.edu.tongji.campusforum.user;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.Campus;

public record ProfileUpdate(String displayName, Campus campus) {
    public ProfileUpdate {
        if (displayName == null || campus == null) throw invalid();
        // Match JavaScript trim, including ideographic spaces and non-breaking spaces.
        displayName = displayName.replaceAll("^[\\s\\p{Z}\\uFEFF]+|[\\s\\p{Z}\\uFEFF]+$", "");
        int length = displayName.codePointCount(0, displayName.length());
        if (length < 2 || length > 40) throw invalid();
    }

    private static BusinessException invalid() {
        return new BusinessException(400, "INVALID_REQUEST", "昵称需为 2—40 个字符，并选择有效校区");
    }
}
