package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.common.BusinessException;

record CommentInput(String body) {
    void validate() {
        if (!ForumText.validBody(body, 2000)) {
            throw new BusinessException(400, "INVALID_REQUEST", "评论不能为空或超过 2000 个字");
        }
    }
}
