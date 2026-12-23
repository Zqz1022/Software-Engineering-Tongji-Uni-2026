package cn.edu.tongji.campusforum.common;

import java.util.List;
import java.util.Set;
import org.springframework.util.MultiValueMap;

/** Strict, bounded admin filters; user text is always a bound SQL parameter. */
public record AdminQuery(long page, int size, String keyword, String status, String assignment,
        Long actorId, String targetType, String targetId) {
    public static AdminQuery parse(MultiValueMap<String,String> params, Set<String> allowed) {
        if (params.keySet().stream().anyMatch(k -> !allowed.contains(k) && !Set.of("page","size").contains(k))) throw invalid();
        String keyword=one(params,"keyword"), status=one(params,"status"), assignment=one(params,"assignment");
        if (keyword!=null && keyword.codePointCount(0,keyword.length())>40) throw invalid();
        if (status!=null && !Set.of("OPEN","RESOLVED","REJECTED").contains(status)) throw invalid();
        if (assignment!=null && !Set.of("ALL","MINE","UNASSIGNED").contains(assignment)) throw invalid();
        String type=one(params,"targetType"), target=one(params,"targetId");
        if (type!=null && (type.isBlank() || type.length()>40) || target!=null && (target.isBlank() || target.length()>80)) throw invalid();
        String actor=one(params,"actorId");
        return new AdminQuery(number(one(params,"page"),1,9007199254740991L),
                (int)number(one(params,"size"),20,100),keyword,status,assignment,
                actor==null?null:number(actor,1,9007199254740991L),type,target);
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
