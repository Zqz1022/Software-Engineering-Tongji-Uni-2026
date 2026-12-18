package cn.edu.tongji.campusforum.forum;

import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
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

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Post create(Principal principal, @RequestBody PostInput input) {
        return posts.create(Long.parseLong(principal.getName()), input);
    }

    @GetMapping("/{postId}")
    public Post get(Principal principal, @PathVariable long postId) {
        return posts.get(Long.parseLong(principal.getName()), postId);
    }

    @PutMapping("/{postId}")
    public Post update(Principal principal, @PathVariable long postId, @RequestBody PostInput input) {
        return posts.update(Long.parseLong(principal.getName()), postId, input);
    }

    @GetMapping("/{postId}/comments")
    public CommentPage listComments(Principal principal, @PathVariable long postId,
            @RequestParam MultiValueMap<String, String> params) {
        return posts.listComments(Long.parseLong(principal.getName()), postId, PageQuery.parse(params));
    }

    @PostMapping("/{postId}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentPage.Comment createComment(Principal principal, @PathVariable long postId,
            @RequestBody CommentInput input) {
        return posts.createComment(Long.parseLong(principal.getName()), postId, input);
    }
}
