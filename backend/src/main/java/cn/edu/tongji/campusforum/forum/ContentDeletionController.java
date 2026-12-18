package cn.edu.tongji.campusforum.forum;

import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ContentDeletionController {
    private final PostService posts;

    public ContentDeletionController(PostService posts) {
        this.posts = posts;
    }

    @DeleteMapping("/posts/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePost(Principal principal, @PathVariable long postId) {
        posts.deletePost(Long.parseLong(principal.getName()), postId);
    }

    @DeleteMapping("/comments/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteComment(Principal principal, @PathVariable long commentId) {
        posts.deleteComment(Long.parseLong(principal.getName()), commentId);
    }
}
