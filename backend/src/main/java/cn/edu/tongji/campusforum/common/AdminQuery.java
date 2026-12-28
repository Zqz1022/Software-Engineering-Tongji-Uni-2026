package cn.edu.tongji.campusforum.common;

import java.util.List;
import java.util.Set;
import org.springframework.util.MultiValueMap;

/** Strict, bounded admin filters; user text is always a bound SQL parameter. */
public record AdminQuery(long page, int size, String keyword, String status, String actorRole,
        String actorName, String targetType, String reportRelated) {
    public static AdminQuery parse(MultiValueMap<String,String> params, Set<String> allowed) {
        if (params.keySet().stream().anyMatch(k -> !allowed.contains(k) && !Set.of("page","size").contains(k))) throw invalid();
        String keyword=one(params,"keyword"), status=one(params,"status");
        if (keyword!=null && keyword.codePointCount(0,keyword.length())>40) throw invalid();
        if (status!=null && !Set.of("OPEN","RESOLVED","REJECTED").contains(status)) throw invalid();
        String type=one(params,"targetType"), related=one(params,"reportRelated");
        String role=one(params,"actorRole"), name=one(params,"actorName");
        if (type!=null && !Set.of("USER","BOARD","POST","COMMENT","MESSAGE","PLAN").contains(type)) throw invalid();
        if (related!=null && !Set.of("true","false").contains(related)) throw invalid();
        if (role!=null && !Set.of("ADMINISTRATOR","MODERATOR").contains(role)) throw invalid();
        if (name!=null && name.codePointCount(0,name.length())>40) throw invalid();
        return new AdminQuery(number(one(params,"page"),1,9007199254740991L),
                (int)number(one(params,"size"),20,100),keyword,status,role,name,type,related);
    }
    private static String one(MultiValueMap<String,String> params,String name) {
        List<String> values=params.get(name);
        if(values==null) return null;
        if(values.size()!=1 || values.getFirst()==null) throw invalid();
        return values.getFirst();
    }
    private static long number(String value,long fallback,long max) {
        if(value==null) return fallback;
        try { long result=Long.parseLong(value); if(result<1 || result>max) throw invalid(); return result; }
        catch(NumberFormatException failure) { throw invalid(); }
    }
    public long offset() { return (page-1)*size; }
    public static void id(long id) { if(id<1 || id>9007199254740991L) throw invalid(); }
    public static BusinessException invalid() { return new BusinessException(400,"INVALID_REQUEST","管理请求参数不正确"); }
}
