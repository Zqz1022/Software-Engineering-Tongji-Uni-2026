package cn.edu.tongji.campusforum.user.api;

public enum Campus {
    SIPING("四平路"), JIADING("嘉定"), HUXI("沪西"), HUBEI("沪北");

    private final String displayName;

    Campus(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() { return displayName; }
}
