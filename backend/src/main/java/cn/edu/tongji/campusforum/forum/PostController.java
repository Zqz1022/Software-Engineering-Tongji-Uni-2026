package cn.edu.tongji.campusforum.forum;

import java.security.Principal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/posts")
public class PostController {
    private final PostService posts;

    public PostController(PostService posts) {
        this.posts = posts;
    }

    @GetMapping
    public PostPage list(Principal principal, @RequestParam MultiValueMap<String, String> params) {
        return posts.list(Long.parseLong(principal.getName()), PostQuery.parse(params));
    }
}
