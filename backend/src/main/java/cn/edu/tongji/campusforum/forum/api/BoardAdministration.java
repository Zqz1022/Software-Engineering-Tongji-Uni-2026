package cn.edu.tongji.campusforum.forum.api;

import cn.edu.tongji.campusforum.common.ActionReason;
import cn.edu.tongji.campusforum.common.AdminQuery;
import java.util.List;

public interface BoardAdministration {
    BoardList list(long actorId);
    BoardAdmin create(long actorId,BoardCreate input);
    BoardAdmin update(long actorId,long id,BoardUpdate input);
    boolean delete(long actorId,long id);
    record BoardDelete(String reason) {
        public void validate() { ActionReason.validate(reason); }
    }
    record BoardAdmin(long id,String code,String name,String description,int sortOrder,boolean enabled) {}
    record BoardList(List<BoardAdmin> items) {}
    record BoardCreate(String code,String name,String description,Integer sortOrder,Boolean enabled,String reason) {
        public void validate() {
            if(code==null || !code.matches("[a-z][a-z0-9-]{0,39}")) throw AdminQuery.invalid();
            new BoardUpdate(name,description,sortOrder,enabled,reason).validate();
        }
    }
    record BoardUpdate(String name,String description,Integer sortOrder,Boolean enabled,String reason) {
        public void validate() {
            ActionReason.validate(reason);
            if(name==null || name.isBlank() || name.codePointCount(0,name.length())>80
                    || description==null || description.codePointCount(0,description.length())>255
                    || sortOrder==null || sortOrder<0 || sortOrder>10000 || enabled==null) throw AdminQuery.invalid();
        }
    }
}
