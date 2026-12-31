export interface paths {
    "/auth/email/codes": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 申请邮箱验证码
         * @description 注册用途遇到已注册邮箱返回 409 EMAIL_REGISTERED，提示登录或找回密码；重置用途的未知邮箱仍返回统一 202 且不发送邮件。验证码 10 分钟有效；相同邮箱 60 秒间隔、每小时 5 次；全站每小时 100 次。发送失败返回 503，重发后旧验证码失效。 验证码最多可输错 5 次；注册与重置合计每邮箱 15 分钟 20 次，全站每分钟 300 次。
         */
        post: operations["requestEmailCode"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/email/register": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 验证邮箱并注册普通账号
         * @description 验证 REGISTER 验证码、创建账号并登录，轮换 SESSION 与 CSRF。昵称 2—40 个 Unicode 码点。不接受角色、会员或账号 ID。相同邮箱只创建一次。 验证码最多可输错 5 次；注册与重置合计每邮箱 15 分钟 20 次，全站每分钟 300 次。
         */
        post: operations["registerEmailAccount"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/email/login": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 邮箱密码登录
         * @description 邮箱不区分大小写；密码保持原样。错误凭据统一 401 INVALID_CREDENTIALS，受限账号返回 403。每邮箱每 15 分钟最多 10 次，全站每分钟 300 次。成功轮换 SESSION 与 CSRF。 验证码最多可输错 5 次；注册与重置合计每邮箱 15 分钟 20 次，全站每分钟 300 次。
         */
        post: operations["loginWithEmail"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/email/password-reset": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 验证邮箱并重置密码
         * @description 验证 RESET_PASSWORD 验证码，更换密码并撤销该账号所有旧会话（包括私聊连接）；不自动登录。注册码不可用于重置。 验证码最多可输错 5 次；注册与重置合计每邮箱 15 分钟 20 次，全站每分钟 300 次。
         */
        post: operations["resetEmailPassword"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/options": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** 获取当前环境的登录能力 */
        get: operations["getLoginOptions"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/csrf": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 获取绑定当前会话的 CSRF token
         * @description 浏览器保存响应中的 SESSION Cookie，并在写请求中回传 Cookie 和指定的 CSRF 请求头。
         */
        get: operations["getCsrfToken"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/me": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** 获取当前普通账号资料 */
        get: operations["getCurrentUser"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/logout": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** 注销当前会话 */
        post: operations["logout"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/dev/session": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 使用固定开发身份建立普通用户会话
         * @description 仅 dev/test 环境可用；prod 不注册该接口。不能选择管理角色或自定义账号。
         */
        post: operations["createDevelopmentSession"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/boards": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取已启用的校园板块
         * @description 要求有效会话和正常账号状态，按 sort_order 与 id 排序。
         */
        get: operations["listBoards"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/auth/permissions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取本人实时管理授权
         * @description 账号正常；VIP 不作为管理角色返回。模块必须再次在服务端判定授权，不信任缓存或客户端。
         */
        get: operations["getPermissions"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/users/me/profile": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取本人资料及展示权益
         * @description 读取本人资料及展示权益
         */
        get: operations["getMyProfile"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        /**
         * 更新本人昵称与校区
         * @description 昵称 trim 后 2—40 码点；校区必须在枚举内。未知字段拒绝，不能在此接口指定头像 URL、身份映射、账号状态、会员或角色。两字段一并提交；头像通过 updateMyAvatar 独立上传。
         */
        patch: operations["updateMyProfile"];
        trace?: never;
    };
    "/users/{userId}/profile": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 查看用户公开主页
         * @description 必须登录。只返回公开资料及有效展示权益，不返回第三方标识、会话、管理范围或订单。受限目标保留公开作者身份，私聊入口由 chat 判定。
         */
        get: operations["getPublicProfile"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/users/me/avatar": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * 上传并替换本人头像
         * @description 仅接收名为 file 的一个 JPEG/PNG 文件，不接受其他文件、表单字段或查询参数。最大 2097152 字节，宽高各不超过 4096 像素；服务端核验实际格式与 MIME，居中裁剪并缩小到不超过 512×512 的 PNG，剥离原文件名和元数据。账号来自会话，事务内替换当前图片及头像 URL；失败不覆盖旧头像。不改昵称、校区、身份映射或权益，不自动重试请求。
         */
        put: operations["updateMyAvatar"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/users/{userId}/avatar": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取本站存储的用户头像
         * @description 仅正常登录账号可读取。始终输出 image/png 并禁止缓存；头像属于公开作者资料，受限目标的头像仍可读取。没有本站头像、用户不存在或版本已替换均返回 404。第三方初始头像直接使用 PublicUser.avatarUrl，不经此接口代理。
         */
        get: operations["getUserAvatar"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/campuses": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取四个校区枚举
         * @description 固定顺序：SIPING 四平路、JIADING 嘉定、HUXI 沪西、HUBEI 沪北。
         */
        get: operations["listCampuses"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/posts": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 浏览、搜索及筛选可见帖子
         * @description 按 createdAt DESC,id DESC。keyword trim 后非空，按标题或正文的字面子串匹配，转义 SQL %/_；与板块、校区条件取交集。排除隐藏/删除帖子及停用板块。指定不存在或停用板块返回 404，合法空结果 items=[]。
         */
        get: operations["listPosts"];
        put?: never;
        /**
         * 发布帖子
         * @description 作者来自会话。trim 校验标题正文非空，正文纯文本；成功生成一帖并可从列表/详情读取。重复点击由客户端禁止并行；结果未知时先查询，不自动重复 POST。
         */
        post: operations["createPost"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/posts/{postId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取帖子详情
         * @description 隐藏/删除、停用板块及不存在均 404。评论从 comments 接口分页获取；权限字段只供 UI，写入时重新验证。
         */
        get: operations["getPost"];
        /**
         * 编辑本人帖子
         * @description 校验原作者且原帖可见，目标板块有效；作者/创建时间不可修改。并发编辑采用最后成功保存者的内容。 移动板块和关联公开举报范围更新在同一事务中提交，见数据设计。
         */
        put: operations["updatePost"];
        post?: never;
        /**
         * 软删除本人帖子
         * @description 仅作者；同作者重复删除返回 204；其他用户 403。保留举报证据，所属评论随帖子对普通访问不可见。
         */
        delete: operations["deletePost"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/posts/{postId}/comments": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取可见评论
         * @description 先检查父帖可见；按 createdAt ASC,id ASC，排除隐藏/删除评论。
         */
        get: operations["listComments"];
        put?: never;
        /**
         * 发表评论
         * @description 父帖可见且 commentsEnabled=true；关闭评论返回 COMMENTS_CLOSED。作者来自会话；纯空白拒绝。
         */
        post: operations["createComment"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/comments/{commentId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        post?: never;
        /**
         * 软删除本人评论
         * @description 仅作者；重复删除 204，不恢复隐藏状态；父帖不可见时仍可执行已知本人评论的删除，不返回正文。
         */
        delete: operations["deleteComment"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/chat/conversations": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取本人会话列表
         * @description 按 id ASC 稳定分页；客户端可对已加载项按末条消息时间展示。只返回本人参与的会话，拉黑不删除历史。
         */
        get: operations["listConversations"];
        put?: never;
        /**
         * 创建或取得双方唯一会话
         * @description 新建/已有均返回 200。双方正常、不自聊且无任一方向拉黑。冲突码 SELF_CHAT 或 CHAT_BLOCKED；对方离线允许。唯一性按排序后的两个用户 ID。
         */
        post: operations["openConversation"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/chat/conversations/{conversationId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取本人会话及未读状态
         * @description 读取本人会话及未读状态
         */
        get: operations["getConversation"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/chat/conversations/{conversationId}/messages": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取历史或重连补齐
         * @description beforeSequence 与 afterSequence 互斥；throughSequence 仅与 afterSequence 同用且不小于它。无游标取最新 limit 条；before 取严格小于游标的最近记录；after 取大于游标且不超过固定 highWatermark 的最早记录。items 总按 sequence ASC。首次补齐返回 highWatermark，后续传 throughSequence 固定上界；next 游标仅 hasMore 时非 null。详情见 chat-events.md。 throughSequence 不得超过当前 lastSequence，越界返回 400。
         */
        get: operations["listMessages"];
        put?: never;
        /**
         * 保存并确认消息
         * @description 首次与同请求重试均 200，成功表示事务已提交。每次先校验当前发送资格；双方拉黑 CHAT_BLOCKED、对方受限 TARGET_RESTRICTED。senderId+clientRequestId 全局去重；同会话同原文返回原消息，不同会话或正文 IDEMPOTENCY_CONFLICT。正文不 trim 后存储，纯空白拒绝。
         */
        post: operations["sendMessage"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/chat/conversations/{conversationId}/read": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * 单调推进本人已读位置
         * @description 指定已展示的本会话 sequence，0 表示初始位置；不得超过 lastSequence。保存 max(旧值,输入)，只把对方且 sequence<=位置的消息计为已读；请求期间新到消息仍计未读。
         */
        put: operations["markConversationRead"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/chat/blocks": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取本人拉黑列表
         * @description 按目标用户 id ASC；不暴露对方拉黑列表。
         */
        get: operations["listBlocks"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/chat/blocks/{userId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * 拉黑另一账号
         * @description 不能拉黑自己；可拉黑受限账号；重复操作 204。与发送串行检查，提交后双方禁止新发送，历史保留。
         */
        put: operations["blockUser"];
        post?: never;
        /**
         * 解除本人发起的拉黑
         * @description 只撤销本人方向，重复操作 204；任一方向仍拉黑则不能发送。
         */
        delete: operations["unblockUser"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/chat/socket-tickets": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 获取 WebSocket 一次性握手票据
         * @description CSRF 保护。256-bit 随机票据，绑定用户及当前 SESSION，有效 30 秒，仅可消费一次；服务端只存 hash。握手仍需 Cookie 和同源 Origin。
         */
        post: operations["createSocketTicket"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/chat/events": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 建立只推送事件的 WebSocket
         * @description 协议 campus-chat.v1，握手还需 Upgrade、Connection、Sec-WebSocket-Key、Sec-WebSocket-Version、Sec-WebSocket-Protocol。仅支持同源 Origin 与有效 SESSION。事件格式见 chat-events.schema.json；发送及保存确认走 HTTP，不在 WebSocket 上接受业务写命令。
         */
        get: operations["connectChatEvents"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/membership/plans": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取在售 VIP 套餐
         * @description 仅 enabled=true，按 id ASC。金额为人民币分，时长为固定 24 小时日。
         */
        get: operations["listPlans"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/membership/payment-options": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取各支付方式接入能力
         * @description 总是返回 ALIPAY 与 WECHAT_PAY；桌面和移动模式独立启用。dev/test 可演示待支付订单，不产生模拟充值。
         */
        get: operations["listPaymentOptions"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/membership/orders": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 分页读取本人订单
         * @description createdAt DESC,id DESC；不接受 buyerId。
         */
        get: operations["listOrders"];
        put?: never;
        /**
         * 创建本人订单及价格快照
         * @description 仅接受 OrderInput，不接收查询参数。按会话购买人和服务端在售套餐创建有效期 30 分钟的订单。购买者+clientRequestId 去重，同参重试返回 201 及原订单，换套餐或渠道返回 409 IDEMPOTENCY_CONFLICT。新订单的套餐下架或不存在返回 404，渠道两种模式均未启用返回 503 FEATURE_UNAVAILABLE。
         */
        post: operations["createOrder"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/membership/orders/{orderId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取本人订单已保存结果
         * @description 纯读取，不触发外部查单或发放；不属于本人时 404。
         */
        get: operations["getOrder"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/membership/orders/{orderId}/checkout": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 生成本人订单支付入口
         * @description 只接受本人 PENDING 且未过期订单；关闭、已支付或过期返回 ORDER_NOT_PAYABLE；同一商户订单重试，不新建订单。ALIPAY 的 DESKTOP/MOBILE 均返回 REDIRECT；WECHAT_PAY 的 DESKTOP 返回 Native QR_CODE，MOBILE 返回 H5 REDIRECT。未启用的模式返回 503 FEATURE_UNAVAILABLE。
         */
        post: operations["checkoutOrder"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/membership/orders/{orderId}/refresh": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 主动查单并恢复一致结果
         * @description 按购买者+订单每 5 秒最多一次；通知与查单进入同一核验及发放事务。渠道失败返回 503，不覆盖既有结果；已成功发放直接返回保存结果。
         */
        post: operations["refreshOrder"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/membership/orders/{orderId}/close": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 关闭未支付订单
         * @description 先核对渠道状态，支付已成功则返回成功订单并发放，不回退为 CLOSED；关闭需渠道确认。未曾调用平台可本地关闭。超时使用同一流程；关闭不退款。
         */
        post: operations["closeOrder"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/membership/me": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取本人实时会员状态
         * @description active = 服务端现在 < expiresAt；到期不改变账号或管理授权，goldName/decorationCode 返回实际可展示值。
         */
        get: operations["getMyMembership"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/membership/decorations": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取平台装扮目录
         * @description 只提供平台内置样式及静态预览，不接受任意 HTML/CSS/外链上传。普通用户可查看目录。
         */
        get: operations["listDecorations"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/membership/me/decoration": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * 选择或清除本人主页装扮
         * @description 有效 VIP 才能设置非 null 装扮，其他账号返回 403 VIP_REQUIRED；null 表示清除，普通账号也可清除。选择必须存在于平台目录。
         */
        put: operations["setMyDecoration"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/reports": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取本人举报记录
         * @description createdAt DESC,id DESC；只返回本人未删除的记录，不显示处理人的私人信息或其他举报人。
         */
        get: operations["listMyReports"];
        put?: never;
        /**
         * 提交公开内容或所收私聊消息举报
         * @description POST/COMMENT 禁止 messageIds；MESSAGE 必填 messageIds，targetId 必须在其中，所有消息必须来自同一会话同一被举报发送者，且举报人是接收者。保存选定证据快照，最多 20 条，不附加上下文历史。同一举报人对同类型同编号的帖子／评论已有 OPEN 举报，或本次任一私信与本人任一 OPEN 举报的已选消息重叠时，整次请求返回 409 REPORT_ALREADY_PENDING，不创建新举报或部分证据；修改原因、调整消息顺序或更换 targetId 均不能绕过。其他用户的举报不阻止本人提交。WITHDRAWN／RESOLVED／REJECTED 不阻止重新举报。
         */
        post: operations["createReport"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/reports/{reportId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取本人举报状态
         * @description 读取本人举报状态
         */
        get: operations["getMyReport"];
        put?: never;
        post?: never;
        /** 从本人历史中删除已撤回或已结案的举报，保留后台证据；待处理返回 REPORT_STILL_OPEN；重复删除返回 204 */
        delete: operations["deleteMyReport"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/reports/{reportId}/messages": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 查看本人私信举报的全部所选消息
         * @description 只读取该举报已保存的消息选择集，按会话 sequence 升序返回 1—20 条，不附带未选上下文；每次验证本人所有权、未个人删除及接收者权限。他人、不存在、已个人删除或非私信举报统一 404。撤回后仍可查阅，账号受限返回 403。
         */
        get: operations["getMyReportMessages"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/reports/{reportId}/withdrawal": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /** 撤回本人待处理举报；WITHDRAWN 重复撤回返回原结果；已处理或已驳回返回 REPORT_ALREADY_RESOLVED */
        post: operations["withdrawMyReport"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/moderation/reports": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 按被举报对象分页读取授权板块公开举报队列
         * @description 按 targetType+targetId 合并，每个对象仅一条。所有统计、排序与原因读取排除 WITHDRAWN，个人删除不影响已结案治理记录。状态优先待处理，否则任一成立为 RESOLVED，其余为 REJECTED。管理员也只读此公开队列，私信治理由 US-17 独立实现。按 firstReportedAt、targetType、targetId 升序。
         */
        get: operations["listModerationReports"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/moderation/reports/{reportId}/evidence": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取获授权的指定举报证据
         * @description 正常管理员可直接核查并处理指定私信举报，无需分派。仅返回举报时选中的消息快照；撤回后不可访问。并发处置只能一个管理员成功，其他请求返回 409 REPORT_ALREADY_RESOLVED；同一处理者完全相同的请求重试幂等。公开举报使用按对象聚合的接口。
         */
        get: operations["getReportEvidence"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/moderation/reports/{reportId}/resolution": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 按权限处理举报并记录理由
         * @description 正常管理员可直接核查并处理指定私信举报，无需分派。仅返回举报时选中的消息快照；撤回后不可访问。并发处置只能一个管理员成功，其他请求返回 409 REPORT_ALREADY_RESOLVED；同一处理者完全相同的请求重试幂等。公开举报使用按对象聚合的接口。
         */
        post: operations["resolveReport"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/moderation/contents/{targetType}/{targetId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 查看授权范围内的内容及恢复条件
         * @description 可读取隐藏／删除内容用于核查，不改变普通用户访问规则。仅 HIDDEN 且板块启用、父帖可见、具有最近隐藏审计时 canRestore=true。已删除内容不能恢复。restoreAuditId 用于恢复时校验最近隐藏记录，避免覆盖后续处置；同时识别旧版 REPORT/举报编号和新版内容引用，不依赖旧记录的 resolution_audit_id。
         */
        get: operations["getManagedContent"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/moderation/content-actions": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 分页查看公开内容处理记录
         * @description 读取既有 audit_event，不生成虚假举报。包含直接隐藏、恢复、评论开关及举报成立／驳回，排除私信和证据读取事件。按 createdAt DESC,id DESC 排序；版主只看当前授权板块，内容移动后按新板块核验。targetType 与 targetId 必须同时提供，查询该对象全部处理历史。标题和作者名为当前值，操作时间、操作人 ID 和理由是历史记录。兼容旧版 REPORT/举报编号引用，通过原举报定位公开对象，原审计不回写；历史 NO_ACTION 仅显示，不可作为新处理方式。
         */
        get: operations["listContentActions"];
        put?: never;
        /**
         * 按板块授权处置公开内容
         * @description 版主限所属板块，管理员全站。HIDE/RESTORE 适用于帖子和评论；CLOSE_COMMENTS/OPEN_COMMENTS 只适用于未删除帖子。RESTORE 必须提交 expectedHideAuditId，与最新隐藏审计严格匹配；已删除、父帖不可见、板块停用或后续处置导致条件变化时返回 409 CONTENT_STATE_CHANGED。恢复同事务新增审计，不改写举报结论、旧操作或旧通知。父帖恢复不自动恢复单独隐藏的评论。
         */
        post: operations["moderateContent"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/admin/boards": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 管理员读取全部板块
         * @description 仅管理员，含停用板块；sortOrder ASC,id ASC。由 forum 服务提供。
         */
        get: operations["listAdminBoards"];
        put?: never;
        /**
         * 管理员创建板块
         * @description code 全局唯一且创建后不变；重复 code 返回 BOARD_CODE_CONFLICT。由 forum 保存，moderation 授权并记录审计。
         */
        post: operations["createBoard"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/admin/boards/{boardId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * 管理员更新板块或停用
         * @description 停用后旧内容在普通列表/搜索/详情隐藏且不能新发帖；重新启用只恢复未隐藏/未删除内容。授权范围仍保存。
         */
        put: operations["updateBoard"];
        post?: never;
        /**
         * 删除已停用板块
         * @description 仅正常管理员；启用中返回 409 BOARD_NOT_DISABLED。删除后退出板块列表，不可重新启用或重新授权版主；保留历史内容、举报和审计，板块代码不复用。重复删除不重复写审计。删除与移除版主范围及审计同事务。
         */
        delete: operations["deleteBoard"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/admin/users": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 管理员查询账号与权限
         * @description 仅管理员；昵称字面子串匹配，id ASC；不返回外部凭据或身份映射。
         */
        get: operations["listAdminUsers"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/admin/users/{userId}/restriction": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * 管理员限制或恢复账号
         * @description 账号受限后拒绝新的业务访问并关闭其 WebSocket；历史/会员期限保留，可信支付通知仍核对并发放。禁止限制本人及最后一个正常管理员，返回 LAST_ADMIN_PROTECTED；其他管理员的限制/恢复均拒绝，返回 409 ADMIN_PEER_PROTECTED，私信处置调用同一保护。
         */
        put: operations["updateRestriction"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/admin/users/{userId}/roles": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * 管理员更新管理授权
         * @description 完整替换 administrator 和板块范围，验证所有板块存在且未删除。不能修改其他管理员的任何管理授权，返回 409 ADMIN_PEER_PROTECTED。本人可在另有 ACTIVE 管理员时撤销自己的身份，最后一个正常管理员返回 409 LAST_ADMIN_PROTECTED；成功后前端更新权限并返回广场，不再刷新后台列表。并发变更锁定管理授权协调行，角色不包含 VIP。
         */
        put: operations["updateRoles"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/admin/users/{id}/membership": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * 管理员调整账号 VIP 到期时间
         * @description 仅正常管理员；可调整本人及非管理员账号，包括未开通或已过期账号；不能调整其他管理员（含受限者），返回 409 ADMIN_PEER_PROTECTED。expectedExpiresAt 必须与当前期限一致（无期限时显式 null），否则返回 409 MEMBERSHIP_STATE_CHANGED。expiresAt 为新绝对期限，null 表示按服务端当前时间立即终止。写入与前后期限审计同事务，不改变管理授权、装扮选择、支付订单及历史发放记录。相同期限不重复写审计。时间精度最多毫秒，范围为 1970—9999 年，展示采用北京时间。
         */
        put: operations["adjustMembershipExpiry"];
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/admin/membership/plans": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 管理员查看全部套餐
         * @description 仅管理员，含下架套餐、排除已删除套餐，id ASC；调用 membership。
         */
        get: operations["listAdminPlans"];
        put?: never;
        /**
         * 管理员创建套餐
         * @description 仅正常管理员，需 CSRF 及操作理由；创建与 CREATE_MEMBERSHIP_PLAN 审计同事务。金额单位为分，币种为 CNY。
         */
        post: operations["createPlan"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/admin/membership/plans/{planId}": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        /**
         * 管理员修改或下架套餐
         * @description 仅正常管理员，需 CSRF 及操作理由；更新与 UPDATE_MEMBERSHIP_PLAN 审计同事务。修改及下架只改变未来订单使用的配置；既有订单的名称、金额、币种和时长快照不变，未付款旧订单仍按原快照支付。套餐写锁与下单快照读锁互斥；多个管理员的完整更新按锁顺序提交，后提交者生效。已删除套餐不可编辑或重新上架（404）；删除接口保留历史引用。
         */
        put: operations["updatePlan"];
        post?: never;
        /**
         * 删除已下架 VIP 套餐
         * @description 仅正常管理员，需 CSRF 和删除理由；在售套餐返回 409 PLAN_NOT_DISABLED。删除后退出用户和管理套餐列表，不可编辑或重新上架；保留套餐引用、历史订单快照、支付及会员权益，未付款旧单仍按原快照处理。删除与 DELETE_MEMBERSHIP_PLAN 审计同事务。重复删除返回 204，不重复写审计；不存在的编号返回 404。
         */
        delete: operations["deletePlan"];
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/admin/membership/orders": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 管理员查询订单
         * @description 仅正常管理员。只读查询，createdAt DESC,id DESC；buyerId 与 orderId 均为精确匹配且取交集。购买人显示名为当前昵称，plan 为下单时快照。不会主动查询支付渠道、关闭超时订单、标记支付成功或发放会员，不返回交易凭据、渠道原始报文及密钥。未知、重复或格式非法的查询参数返回 400，越界页返回空列表及真实 total。
         */
        get: operations["listAdminOrders"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/admin/audit-events": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 管理员查询治理操作记录
         * @description createdAt DESC,id DESC；审计不可通过业务 API 修改或删除。私聊正文和认证凭据不进入审计。 操作人按当前角色和昵称字面子串筛选；兼任管理员和版主归管理员，已失去管理授权者仍可在全部及昵称查询中找到。targetType 按实际对象类型筛选（历史 REPORT 引用解析至帖子、评论或私信），reportRelated 单独区分举报核查/处置与直接操作；省略表示全部。响应保留原始审计对象引用，并附加 objectType、reportRelated、actorName、actorRole。
         */
        get: operations["listAuditEvents"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/payments/alipay/notify": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 接收支付宝通知
         * @description 仅此精确通知路径豁免 CSRF；服务端验证平台签名、商户/应用、订单、渠道、金额、币种、交易状态。事务提交后才成功应答；重复可信成功通知返回成功，不重复发放。协议及配置见 external-integrations.md。
         */
        post: operations["receiveAlipayNotification"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/payments/wechat/notify": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 接收微信支付通知
         * @description 仅此精确通知路径豁免 CSRF；服务端验证平台签名、商户/应用、订单、渠道、金额、币种、交易状态。事务提交后才成功应答；重复可信成功通知返回成功，不重复发放。协议及配置见 external-integrations.md。
         */
        post: operations["receiveWechatPayNotification"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/moderation/reports/{targetType}/{targetId}/evidence": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 读取同一公开对象的有效举报原因与各自证据
         * @description 只含未撤回举报；每条保留各自提交时的内容快照和处理结果，不返回举报人身份。所有举报均撤回时返回 404。读取记录脱敏访问审计。
         */
        get: operations["getReportedTarget"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/moderation/reports/{targetType}/{targetId}/resolution": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 统一处理一个公开对象的全部待处理举报
         * @description reportIds 必须是已核查的全部待处理举报集合；新增、撤回或其他处置导致集合变化返回 409 REPORT_SET_CHANGED。HIDE_CONTENT 为举报成立，隐藏内容并给内容作者发送一条系统消息；DISMISS 驳回，不发成立通知。同一批次完全相同的 action+reason+reportIds 重试幂等。内容、批量状态、审计、系统消息同事务，任何一步失败全部回滚。
         */
        post: operations["resolveReportedTarget"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/notifications": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 分页读取本人的系统消息
         * @description 按 createdAt DESC,id DESC；只返回本人消息，通知不包含举报人身份或举报原因。
         */
        get: operations["listSystemNotifications"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/notifications/unread-count": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /** 读取本人未读系统消息数 */
        get: operations["getSystemNotificationUnreadCount"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/notifications/{id}/read": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        get?: never;
        put?: never;
        /**
         * 将本人系统消息标记已读
         * @description 本人已读消息重复操作返回原 readAt；其他人的消息和不存在的消息均返回 404。
         */
        post: operations["readSystemNotification"];
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
    "/admin/message-reports": {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        /**
         * 管理员查询私信举报元数据
         * @description 排除撤回记录；不返回举报人身份、正文、举报原因和处置理由。按 createdAt、id 升序。个人删除结案记录不影响治理查询。
         */
        get: operations["listPrivateReports"];
        put?: never;
        post?: never;
        delete?: never;
        options?: never;
        head?: never;
        patch?: never;
        trace?: never;
    };
}
export type webhooks = Record<string, never>;
export interface components {
    schemas: {
        ReportedTarget: {
            /** @enum {string} */
            targetType: "POST" | "COMMENT";
            /** Format: int64 */
            targetId: number;
            /** Format: int64 */
            boardId: number;
            targetAuthorName: string;
            /** @enum {string} */
            status: "OPEN" | "RESOLVED" | "REJECTED";
            /** Format: int64 */
            reportCount: number;
            /** Format: int64 */
            pendingCount: number;
            /** Format: date-time */
            firstReportedAt: string;
            /** Format: date-time */
            lastReportedAt: string;
        };
        ReportTargetQueue: {
            items: components["schemas"]["ReportedTarget"][];
            /** Format: int64 */
            page: number;
            /** Format: int64 */
            size: number;
            /** Format: int64 */
            total: number;
        };
        ReportTargetReason: {
            /** Format: int64 */
            id: number;
            reason: string;
            /** @enum {string} */
            status: "OPEN" | "RESOLVED" | "REJECTED";
            /** Format: date-time */
            createdAt: string;
            contentSnapshot: string;
            /** @enum {string|null} */
            outcome: "HIDE_CONTENT" | "DISMISS" | null;
            resolutionReason: string | null;
            /** Format: date-time */
            resolvedAt: string | null;
        };
        ReportTargetEvidence: {
            target: components["schemas"]["ReportedTarget"];
            targetLabel: string;
            targetUrl: string | null;
            reports: components["schemas"]["ReportTargetReason"][];
        };
        ReportTargetResolution: {
            /** @enum {string} */
            action: "HIDE_CONTENT" | "DISMISS";
            reason: string;
            reportIds: number[];
        };
        SystemNotification: {
            /** Format: int64 */
            id: number;
            /** @enum {string} */
            targetType: "POST" | "COMMENT" | "MESSAGE";
            /** Format: int64 */
            targetId: number;
            targetLabel: string;
            title: string;
            content: string;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            readAt: string | null;
        };
        SystemNotificationPage: {
            items: components["schemas"]["SystemNotification"][];
            /** Format: int64 */
            page: number;
            /** Format: int64 */
            size: number;
            /** Format: int64 */
            total: number;
        };
        SystemNotificationUnread: {
            /** Format: int64 */
            unreadCount: number;
        };
        /**
         * Format: email
         * @description 去除首尾空白后转小写，仅支持 ASCII 邮箱；不自动合并别名。
         */
        EmailAddress: string;
        /** @description 8—64 个 UTF-16 代码单元，保持大小写与空白原样，不允许全空白；存储 PBKDF2 哈希。 */
        AccountPassword: string;
        VerificationCode: string;
        EmailCodeRequest: {
            email: components["schemas"]["EmailAddress"];
            /** @enum {string} */
            purpose: "REGISTER" | "RESET_PASSWORD";
        };
        EmailRegistration: {
            email: components["schemas"]["EmailAddress"];
            code: components["schemas"]["VerificationCode"];
            password: components["schemas"]["AccountPassword"];
            /** @description trim 后按 Unicode 码点计数。 */
            displayName: string;
        };
        EmailLogin: {
            email: components["schemas"]["EmailAddress"];
            password: components["schemas"]["AccountPassword"];
        };
        EmailPasswordReset: {
            email: components["schemas"]["EmailAddress"];
            code: components["schemas"]["VerificationCode"];
            password: components["schemas"]["AccountPassword"];
        };
        EmailCodeReceipt: {
            /** @description 前端重发倒计时；受理不代表收件箱已投递成功。 */
            retryAfterSeconds: number;
        };
        LoginOptions: {
            devLoginEnabled: boolean;
            /** @description 邮箱验证码服务是否启用；密码登录始终可用。 */
            emailVerificationEnabled: boolean;
        };
        Csrf: {
            /** @enum {string} */
            headerName: "X-CSRF-TOKEN";
            token: string;
        };
        User: {
            /** Format: int64 */
            id: number;
            displayName: string;
            /** @enum {string} */
            status: "ACTIVE" | "RESTRICTED";
        };
        Board: {
            /** Format: int64 */
            id: number;
            code: string;
            name: string;
            description: string;
        };
        BoardList: {
            items: components["schemas"]["Board"][];
        };
        ApiError: {
            code: string;
            message: string;
            status: number;
        };
        /**
         * Format: int64
         * @description JSON 安全整数；数据库使用 BIGINT，生成值不得超过 2^53-1。
         */
        ResourceId: number;
        /** @enum {string} */
        Campus: "SIPING" | "JIADING" | "HUXI" | "HUBEI";
        /** @enum {string} */
        PaymentChannel: "ALIPAY" | "WECHAT_PAY";
        OrderId: string;
        PermissionSet: {
            administrator: boolean;
            moderatedBoardIds: number[];
        };
        MembershipView: {
            active: boolean;
            /** Format: date-time */
            expiresAt: string | null;
            goldName: boolean;
            decorationCode: string | null;
        };
        PublicUser: {
            /** Format: int64 */
            id: number;
            displayName: string;
            /**
             * Format: uri-reference
             * @description 首次渠道提供的可信 HTTPS 地址，或用户上传后的 /api/v1/users/{id}/avatar?v={version} 同源相对地址；后续登录不覆盖本站头像。
             */
            avatarUrl: string | null;
            /** @enum {string|null} */
            campus: "SIPING" | "JIADING" | "HUXI" | "HUBEI" | null;
            membership: components["schemas"]["MembershipView"];
        };
        AvatarResponse: {
            /** Format: uri-reference */
            avatarUrl: string;
        };
        ProfileUpdate: {
            displayName: string;
            campus: components["schemas"]["Campus"];
        };
        CampusItem: {
            code: components["schemas"]["Campus"];
            name: string;
        };
        CampusList: {
            items: components["schemas"]["CampusItem"][];
        };
        PostInput: {
            title: string;
            body: string;
            /** Format: int64 */
            boardId: number;
            campus: components["schemas"]["Campus"];
        };
        PostPermissions: {
            canEdit: boolean;
            canDelete: boolean;
            canComment: boolean;
            canReport: boolean;
            canChatWithAuthor: boolean;
        };
        PostSummary: {
            /** Format: int64 */
            id: number;
            title: string;
            excerpt: string;
            /** Format: int64 */
            boardId: number;
            campus: components["schemas"]["Campus"];
            author: components["schemas"]["PublicUser"];
            /** Format: int64 */
            commentCount: number;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
            commentsEnabled: boolean;
        };
        Post: {
            /** Format: int64 */
            id: number;
            title: string;
            excerpt: string;
            /** Format: int64 */
            boardId: number;
            campus: components["schemas"]["Campus"];
            author: components["schemas"]["PublicUser"];
            /** Format: int64 */
            commentCount: number;
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            updatedAt: string;
            commentsEnabled: boolean;
            body: string;
            permissions: components["schemas"]["PostPermissions"];
        };
        PostPage: {
            items: components["schemas"]["PostSummary"][];
            /** Format: int64 */
            page: number;
            /** Format: int64 */
            size: number;
            /** Format: int64 */
            total: number;
        };
        CommentInput: {
            body: string;
        };
        Comment: {
            /** Format: int64 */
            id: number;
            /** Format: int64 */
            postId: number;
            body: string;
            author: components["schemas"]["PublicUser"];
            /** Format: date-time */
            createdAt: string;
            canDelete: boolean;
            canReport: boolean;
        };
        CommentPage: {
            items: components["schemas"]["Comment"][];
            /** Format: int64 */
            page: number;
            /** Format: int64 */
            size: number;
            /** Format: int64 */
            total: number;
        };
        ConversationStart: {
            /** Format: int64 */
            targetUserId: number;
        };
        MessageInput: {
            /** Format: uuid */
            clientRequestId: string;
            body: string;
        };
        Message: {
            /** Format: int64 */
            id: number;
            /** Format: int64 */
            conversationId: number;
            /** Format: int64 */
            sequence: number;
            /** Format: int64 */
            senderId: number;
            /** Format: uuid */
            clientRequestId: string;
            body: string;
            /** Format: date-time */
            createdAt: string;
        };
        Conversation: {
            /** Format: int64 */
            id: number;
            peer: components["schemas"]["PublicUser"];
            lastMessage: {
                /** Format: int64 */
                id: number;
                /** Format: int64 */
                conversationId: number;
                /** Format: int64 */
                sequence: number;
                /** Format: int64 */
                senderId: number;
                /** Format: uuid */
                clientRequestId: string;
                body: string;
                /** Format: date-time */
                createdAt: string;
            } | null;
            /** Format: int64 */
            lastSequence: number;
            /** Format: int64 */
            readUpToSequence: number;
            /** Format: int64 */
            unreadCount: number;
            canSend: boolean;
            blockedByMe: boolean;
            /** Format: date-time */
            createdAt: string;
        };
        ConversationPage: {
            items: components["schemas"]["Conversation"][];
            /** Format: int64 */
            page: number;
            /** Format: int64 */
            size: number;
            /** Format: int64 */
            total: number;
        };
        MessageWindow: {
            items: components["schemas"]["Message"][];
            /** Format: int64 */
            highWatermark: number;
            hasMore: boolean;
            /** Format: int64 */
            nextBeforeSequence: number | null;
            /** Format: int64 */
            nextAfterSequence: number | null;
        };
        ReadPosition: {
            /** Format: int64 */
            readUpToSequence: number;
        };
        Block: {
            user: components["schemas"]["PublicUser"];
            /** Format: date-time */
            createdAt: string;
        };
        BlockPage: {
            items: components["schemas"]["Block"][];
            /** Format: int64 */
            page: number;
            /** Format: int64 */
            size: number;
            /** Format: int64 */
            total: number;
        };
        SocketTicket: {
            ticket: string;
            /** Format: date-time */
            expiresAt: string;
            /** @enum {string} */
            webSocketPath: "/api/v1/chat/events";
        };
        Plan: {
            /** Format: int64 */
            id: number;
            name: string;
            /** Format: int64 */
            priceFen: number;
            /** @enum {string} */
            currency: "CNY";
            /** Format: int64 */
            durationDays: number;
            enabled: boolean;
        };
        PlanList: {
            items: components["schemas"]["Plan"][];
        };
        PlanSnapshot: {
            /** Format: int64 */
            planId: number;
            name: string;
            /** Format: int64 */
            priceFen: number;
            /** @enum {string} */
            currency: "CNY";
            /** Format: int64 */
            durationDays: number;
        };
        OrderInput: {
            /** Format: int64 */
            planId: number;
            channel: components["schemas"]["PaymentChannel"];
            /** Format: uuid */
            clientRequestId: string;
        };
        Order: {
            id: components["schemas"]["OrderId"];
            channel: components["schemas"]["PaymentChannel"];
            plan: components["schemas"]["PlanSnapshot"];
            /** @enum {string} */
            paymentStatus: "PENDING" | "SUCCEEDED" | "CLOSED";
            /** @enum {string} */
            grantStatus: "NOT_GRANTED" | "GRANTED";
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            expiresAt: string;
            /** Format: date-time */
            paidAt: string | null;
            /** Format: date-time */
            grantedAt: string | null;
            /** Format: date-time */
            grantedUntil: string | null;
        };
        OrderPage: {
            items: components["schemas"]["Order"][];
            /** Format: int64 */
            page: number;
            /** Format: int64 */
            size: number;
            /** Format: int64 */
            total: number;
        };
        CheckoutInput: {
            /** @enum {string} */
            clientType: "DESKTOP" | "MOBILE";
        };
        Checkout: {
            orderId: components["schemas"]["OrderId"];
            /** @enum {string} */
            mode: "REDIRECT" | "QR_CODE";
            /** Format: uri */
            url: string;
            /** Format: date-time */
            expiresAt: string;
        };
        PaymentOptions: {
            items: {
                channel: components["schemas"]["PaymentChannel"];
                desktopEnabled: boolean;
                mobileEnabled: boolean;
            }[];
        };
        Decoration: {
            code: string;
            name: string;
            previewPath: string;
            vipOnly: boolean;
        };
        DecorationList: {
            items: components["schemas"]["Decoration"][];
        };
        DecorationChoice: {
            decorationCode: string | null;
        };
        ReportInput: {
            /** @enum {string} */
            targetType: "POST" | "COMMENT" | "MESSAGE";
            /** Format: int64 */
            targetId: number;
            reason: string;
            messageIds?: number[];
        };
        Report: {
            /** Format: int64 */
            id: number;
            /** @enum {string} */
            targetType: "POST" | "COMMENT" | "MESSAGE";
            /** Format: int64 */
            targetId: number;
            reason: string;
            /** @enum {string} */
            status: "OPEN" | "RESOLVED" | "REJECTED" | "WITHDRAWN";
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            resolvedAt: string | null;
            /** @enum {string|null} */
            outcome: "HIDE_CONTENT" | "RESTRICT_ACCOUNT" | "NO_ACTION" | "DISMISS" | null;
            resolutionReason: string | null;
            /**
             * Format: date-time
             * @description 撤回时间，未撤回为 null；与管理员处理时间分开保存。
             */
            withdrawnAt: string | null;
            /** @description 供详情展示的可访问内容标题或摘要；私信为按 sequence 排序的首条消息前 80 码点加“等N条私信”；不可访问时为提示文字。 */
            targetLabel: string;
            /** @description 站内相对链接，帖子详情、评论所在页及锚点、消息所在会话及 reportId 查询参数（读取完整选择集）与首条锚点；不可访问时为 null，目的页仍校验权限。 */
            targetUrl: string | null;
            /** @description 根据服务端保存的被举报作者身份读取其当前显示名；列表与详情标题使用“对{显示名}的{类型}的举报”，不展示全站编号。 */
            targetAuthorName: string;
        };
        ReportedMessages: {
            /** Format: int64 */
            conversationId: number;
            /** Format: int64 */
            senderId: number;
            /** @description 按 sequence 升序，严格为此次举报的选择集，不扩展上下文。 */
            messages: {
                /** Format: int64 */
                id: number;
                /** Format: int64 */
                sequence: number;
                body: string;
                /** Format: date-time */
                createdAt: string;
            }[];
        };
        ReportPage: {
            items: components["schemas"]["Report"][];
            /** Format: int64 */
            page: number;
            /** Format: int64 */
            size: number;
            /** Format: int64 */
            total: number;
        };
        ReportQueueItem: {
            /** Format: int64 */
            id: number;
            /** @enum {string} */
            targetType: "POST" | "COMMENT" | "MESSAGE";
            /** Format: int64 */
            targetId: number;
            /** @enum {string} */
            status: "OPEN" | "RESOLVED" | "REJECTED" | "WITHDRAWN";
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            resolvedAt: string | null;
            /** @enum {string|null} */
            outcome: "HIDE_CONTENT" | "RESTRICT_ACCOUNT" | "NO_ACTION" | "DISMISS" | null;
            /** Format: int64 */
            reporterId: number;
            /** Format: int64 */
            boardId: number | null;
            /** @description 被举报作者当前显示名；队列不含举报原因、处置理由或内容摘要。 */
            targetAuthorName: string;
        };
        ReportQueue: {
            items: components["schemas"]["ReportQueueItem"][];
            /** Format: int64 */
            page: number;
            /** Format: int64 */
            size: number;
            /** Format: int64 */
            total: number;
        };
        ReportEvidence: {
            report: components["schemas"]["ReportDetail"];
            messages: components["schemas"]["Message"][];
            contentSnapshot: string | null;
        };
        ReportResolution: {
            /** @enum {string} */
            action: "RESTRICT_ACCOUNT" | "DISMISS";
            reason: string;
        };
        ContentAction: {
            /** @enum {string} */
            targetType: "POST" | "COMMENT";
            /** Format: int64 */
            targetId: number;
            /** @enum {string} */
            action: "HIDE" | "RESTORE" | "CLOSE_COMMENTS" | "OPEN_COMMENTS";
            reason: string;
            /**
             * Format: int64
             * @description RESTORE 必填，使用详情返回的 restoreAuditId；其他操作不提交。
             */
            expectedHideAuditId?: number;
        } & ({
            /** @enum {string} */
            action?: "RESTORE";
        } | {
            /** @enum {string} */
            action?: "HIDE" | "CLOSE_COMMENTS" | "OPEN_COMMENTS";
        });
        ContentActivity: {
            /** Format: int64 */
            id: number;
            /** Format: int64 */
            actorId: number;
            actorName: string;
            /** @enum {string} */
            action: "HIDE" | "RESTORE" | "CLOSE_COMMENTS" | "OPEN_COMMENTS" | "RESOLVE_REPORT_HIDE_CONTENT" | "RESOLVE_REPORT_DISMISS" | "RESOLVE_REPORT_NO_ACTION";
            /** @enum {string} */
            targetType: "POST" | "COMMENT";
            /** Format: int64 */
            targetId: number;
            targetAuthorName: string;
            targetLabel: string;
            /** Format: int64 */
            boardId: number;
            boardName: string;
            reason: string;
            /** Format: date-time */
            createdAt: string;
        };
        ContentActivityPage: {
            items: components["schemas"]["ContentActivity"][];
            /** Format: int64 */
            page: number;
            size: number;
            /** Format: int64 */
            total: number;
        };
        ManagedContent: {
            /** @enum {string} */
            targetType: "POST" | "COMMENT";
            /** Format: int64 */
            targetId: number;
            /** Format: int64 */
            boardId: number;
            boardName: string;
            authorName: string;
            label: string;
            body: string;
            /** @enum {string} */
            visibility: "VISIBLE" | "HIDDEN" | "DELETED";
            boardEnabled: boolean;
            /**
             * @description POST 使用 VISIBLE；COMMENT 为所属帖子的当前状态。
             * @enum {string}
             */
            parentVisibility: "VISIBLE" | "HIDDEN" | "DELETED";
            commentsEnabled: boolean;
            /** Format: date-time */
            createdAt: string;
        };
        ManagedContentDetail: {
            content: components["schemas"]["ManagedContent"];
            /** Format: int64 */
            restoreAuditId: number | null;
            canRestore: boolean;
            restoreBlockedReason: string | null;
            targetUrl: string | null;
        };
        Audit: {
            /**
             * Format: date-time
             * @description 人工改期前的期限；此前未开通或其他审计动作时为 null。
             */
            previousExpiresAt?: string | null;
            /**
             * Format: date-time
             * @description 人工改期后的期限；其他审计动作时为 null。
             */
            newExpiresAt?: string | null;
            /** Format: int64 */
            id: number;
            /** Format: int64 */
            actorId: number;
            action: string;
            targetType: string;
            targetId: string;
            reason: string;
            /** Format: date-time */
            createdAt: string;
            /** @enum {string} */
            result: "SUCCEEDED";
        };
        AuditPage: {
            items: components["schemas"]["AdminAudit"][];
            /** Format: int64 */
            page: number;
            /** Format: int64 */
            size: number;
            /** Format: int64 */
            total: number;
        };
        BoardAdmin: {
            /** Format: int64 */
            id: number;
            code: string;
            name: string;
            description: string;
            /** Format: int64 */
            sortOrder: number;
            enabled: boolean;
        };
        BoardAdminList: {
            items: components["schemas"]["BoardAdmin"][];
        };
        BoardCreate: {
            code: string;
            name: string;
            description: string;
            /** Format: int64 */
            sortOrder: number;
            enabled: boolean;
            reason: string;
        };
        BoardUpdate: {
            name: string;
            description: string;
            /** Format: int64 */
            sortOrder: number;
            enabled: boolean;
            reason: string;
        };
        MembershipExpiryUpdate: {
            /**
             * Format: date-time
             * @description 列表读取的原到期时间，含时区，最多毫秒；原来无期限时显式 null。
             */
            expectedExpiresAt: string | null;
            /**
             * Format: date-time
             * @description 新绝对期限，含时区，范围 1970—9999 年，最多毫秒；null 表示立即终止，使用服务端当前时间。
             */
            expiresAt: string | null;
            reason: string;
        };
        AdminUser: {
            membership: components["schemas"]["MembershipView"];
            /** Format: int64 */
            id: number;
            displayName: string;
            /** @enum {string} */
            status: "ACTIVE" | "RESTRICTED";
            permissions: components["schemas"]["PermissionSet"];
        };
        AdminUserPage: {
            /**
             * Format: int64
             * @description 全站 ACTIVE 管理员数量，不受当前昵称筛选或分页影响；前端用来禁用最后一名管理员的身份取消，写入仍以后端实时校验为准。
             */
            activeAdministratorCount: number;
            items: components["schemas"]["AdminUser"][];
            /** Format: int64 */
            page: number;
            /** Format: int64 */
            size: number;
            /** Format: int64 */
            total: number;
        };
        RestrictionUpdate: {
            restricted: boolean;
            reason: string;
        };
        RoleUpdate: {
            administrator: boolean;
            moderatedBoardIds: number[];
            reason: string;
        };
        PlanDelete: {
            reason: string;
        };
        PlanInput: {
            name: string;
            /** Format: int64 */
            priceFen: number;
            /** @enum {string} */
            currency: "CNY";
            /** Format: int64 */
            durationDays: number;
            enabled: boolean;
            reason: string;
        };
        AdminOrder: {
            buyerDisplayName: string;
            id: components["schemas"]["OrderId"];
            channel: components["schemas"]["PaymentChannel"];
            plan: components["schemas"]["PlanSnapshot"];
            /** @enum {string} */
            paymentStatus: "PENDING" | "SUCCEEDED" | "CLOSED";
            /** @enum {string} */
            grantStatus: "NOT_GRANTED" | "GRANTED";
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            expiresAt: string;
            /** Format: date-time */
            paidAt: string | null;
            /** Format: date-time */
            grantedAt: string | null;
            /** Format: date-time */
            grantedUntil: string | null;
            /** Format: int64 */
            buyerId: number;
        };
        AdminOrderPage: {
            items: components["schemas"]["AdminOrder"][];
            /** Format: int64 */
            page: number;
            /** Format: int64 */
            size: number;
            /** Format: int64 */
            total: number;
        };
        AlipayNotification: {
            sign: string;
            sign_type: string;
            app_id: string;
            out_trade_no: string;
            trade_no: string;
            trade_status: string;
            total_amount: string;
            seller_id: string;
            notify_id?: string;
            notify_time?: string;
        } & {
            [key: string]: string;
        };
        WechatNotification: {
            id: string;
            /** Format: date-time */
            create_time: string;
            event_type: string;
            resource_type: string;
            summary?: string;
            resource: {
                /** @enum {string} */
                algorithm: "AEAD_AES_256_GCM";
                ciphertext: string;
                nonce: string;
                associated_data?: string;
                original_type?: string;
            } & {
                [key: string]: unknown;
            };
        } & {
            [key: string]: unknown;
        };
        WechatNotificationFailure: {
            /** @enum {string} */
            code: "FAIL";
            message: string;
        };
        ReportDetail: {
            /** Format: int64 */
            id: number;
            /** @enum {string} */
            targetType: "POST" | "COMMENT" | "MESSAGE";
            /** Format: int64 */
            targetId: number;
            reason: string;
            /** @enum {string} */
            status: "OPEN" | "RESOLVED" | "REJECTED" | "WITHDRAWN";
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            resolvedAt: string | null;
            /** @enum {string|null} */
            outcome: "HIDE_CONTENT" | "RESTRICT_ACCOUNT" | "NO_ACTION" | "DISMISS" | null;
            resolutionReason: string | null;
            /** Format: int64 */
            reporterId: number;
            /** Format: int64 */
            boardId: number | null;
            /** @description 被举报作者当前显示名；队列不含举报原因、处置理由或内容摘要。 */
            targetAuthorName: string;
            targetLabel: string;
            /** @description 当前可见公开内容的站内定位地址，不可见时为 null；历史快照仍可在 contentSnapshot 查看。 */
            targetUrl: string | null;
            /** Format: date-time */
            withdrawnAt: string | null;
        };
        PrivateReportSummary: {
            /** Format: int64 */
            id: number;
            /** @enum {string} */
            targetType: "MESSAGE";
            /** Format: int64 */
            targetId: number;
            /** @enum {string} */
            status: "OPEN" | "RESOLVED" | "REJECTED";
            /** Format: date-time */
            createdAt: string;
            /** Format: date-time */
            resolvedAt: string | null;
            /** @enum {string|null} */
            outcome: "RESTRICT_ACCOUNT" | "DISMISS" | null;
            targetAuthorName: string;
        };
        PrivateReportPage: {
            items: components["schemas"]["PrivateReportSummary"][];
            /** Format: int64 */
            page: number;
            size: number;
            /** Format: int64 */
            total: number;
        };
        PrivateEvidenceMessage: {
            /** Format: int64 */
            id: number;
            /** Format: int64 */
            conversationId: number;
            /** Format: int64 */
            senderId: number;
            /** Format: int64 */
            sequence: number;
            body: string;
            /** Format: date-time */
            createdAt: string;
        };
        PrivateReportEvidence: {
            report: components["schemas"]["Report"];
            messages: components["schemas"]["PrivateEvidenceMessage"][];
        };
        BoardDelete: {
            reason: string;
        };
        AdminAudit: {
            /**
             * Format: date-time
             * @description 人工改期前的期限；此前未开通或其他审计动作时为 null。
             */
            previousExpiresAt?: string | null;
            /**
             * Format: date-time
             * @description 人工改期后的期限；其他审计动作时为 null。
             */
            newExpiresAt?: string | null;
            /** Format: int64 */
            id: number;
            /** Format: int64 */
            actorId: number;
            action: string;
            targetType: string;
            targetId: string;
            reason: string;
            /** Format: date-time */
            createdAt: string;
            /** @enum {string} */
            result: "SUCCEEDED";
            actorName: string;
            /** @enum {string} */
            actorRole: "ADMINISTRATOR" | "MODERATOR" | "NONE";
            /** @description 实际对象类型，历史举报引用解析为 POST/COMMENT/MESSAGE；历史对象已不存在时为 null。 */
            objectType: string | null;
            reportRelated: boolean;
        };
    };
    responses: {
        /** @description 未登录或会话失效 */
        Unauthenticated: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/json": components["schemas"]["ApiError"];
            };
        };
        /** @description CSRF 校验失败、账号受限或权限不足 */
        Forbidden: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/json": components["schemas"]["ApiError"];
            };
        };
        /** @description INVALID_REQUEST：字段、长度、枚举或游标组合不合法。 */
        BadRequest: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/json": components["schemas"]["ApiError"];
            };
        };
        /** @description NOT_FOUND：对象不存在或不属于当前用户；不泄露他人订单、会话与举报。 */
        NotFound: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/json": components["schemas"]["ApiError"];
            };
        };
        /** @description 业务冲突；具体 code 见各操作及 README。 */
        Conflict: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/json": components["schemas"]["ApiError"];
            };
        };
        /** @description PROVIDER_UNAVAILABLE 或 FEATURE_UNAVAILABLE；操作未确认成功，可重新发起或查询。 */
        Unavailable: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/json": components["schemas"]["ApiError"];
            };
        };
        /** @description RATE_LIMITED；按 Retry-After 秒数重试。 */
        TooManyRequests: {
            headers: {
                "Retry-After"?: number;
                [name: string]: unknown;
            };
            content: {
                "application/json": components["schemas"]["ApiError"];
            };
        };
        /** @description INTERNAL_ERROR：内部失败，不表示写入成功。 */
        InternalError: {
            headers: {
                [name: string]: unknown;
            };
            content: {
                "application/json": components["schemas"]["ApiError"];
            };
        };
    };
    parameters: {
        /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
        CsrfHeader: string;
    };
    requestBodies: never;
    headers: never;
    pathItems: never;
}
export type $defs = Record<string, never>;
export interface operations {
    requestEmailCode: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["EmailCodeRequest"];
            };
        };
        responses: {
            /** @description 操作成功 */
            202: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["EmailCodeReceipt"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            409: components["responses"]["Conflict"];
            429: components["responses"]["TooManyRequests"];
            503: components["responses"]["Unavailable"];
        };
    };
    registerEmailAccount: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["EmailRegistration"];
            };
        };
        responses: {
            /** @description 操作成功 */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["User"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            409: components["responses"]["Conflict"];
            429: components["responses"]["TooManyRequests"];
            503: components["responses"]["Unavailable"];
        };
    };
    loginWithEmail: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["EmailLogin"];
            };
        };
        responses: {
            /** @description 操作成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["User"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            409: components["responses"]["Conflict"];
            429: components["responses"]["TooManyRequests"];
            503: components["responses"]["Unavailable"];
        };
    };
    resetEmailPassword: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["EmailPasswordReset"];
            };
        };
        responses: {
            /** @description 操作成功 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            409: components["responses"]["Conflict"];
            429: components["responses"]["TooManyRequests"];
            503: components["responses"]["Unavailable"];
        };
    };
    getLoginOptions: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 登录能力 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["LoginOptions"];
                };
            };
        };
    };
    getCsrfToken: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description CSRF 请求头名称与 token */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Csrf"];
                };
            };
        };
    };
    getCurrentUser: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 有效且未受限的当前账号 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["User"];
                };
            };
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
        };
    };
    logout: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 当前会话已失效 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            403: components["responses"]["Forbidden"];
        };
    };
    createDevelopmentSession: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": {
                    /** Format: int64 */
                    userId: number;
                };
            };
        };
        responses: {
            /** @description 会话已创建并更换会话标识 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["User"];
                };
            };
            /** @description 开发身份不合法 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiError"];
                };
            };
            403: components["responses"]["Forbidden"];
            /** @description 当前环境未启用开发登录 */
            404: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiError"];
                };
            };
        };
    };
    listBoards: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 板块列表 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["BoardList"];
                };
            };
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
        };
    };
    getPermissions: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PermissionSet"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    getMyProfile: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PublicUser"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    updateMyProfile: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ProfileUpdate"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PublicUser"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    getPublicProfile: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                userId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PublicUser"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    updateMyAvatar: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "multipart/form-data": {
                    /**
                     * Format: binary
                     * @description 非空 JPEG/PNG，最多 2097152 字节。
                     */
                    file: string;
                };
            };
        };
        responses: {
            /** @description 保存成功，返回包含新版本号的本站头像地址 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AvatarResponse"];
                };
            };
            /** @description INVALID_AVATAR（图片不合法）或 INVALID_REQUEST（字段不合法）；不写入 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiError"];
                };
            };
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            /** @description AVATAR_TOO_LARGE；文件超过 2 MiB 或 multipart 请求超过 3 MiB */
            413: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ApiError"];
                };
            };
            500: components["responses"]["InternalError"];
        };
    };
    getUserAvatar: {
        parameters: {
            query: {
                v: string;
            };
            header?: never;
            path: {
                userId: components["schemas"]["ResourceId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 经服务端重编码的 PNG 图片 */
            200: {
                headers: {
                    "Cache-Control"?: "no-store";
                    [name: string]: unknown;
                };
                content: {
                    "image/png": string;
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    listCampuses: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["CampusList"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    listPosts: {
        parameters: {
            query?: {
                page?: number;
                size?: number;
                boardId?: number;
                campus?: components["schemas"]["Campus"];
                keyword?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PostPage"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    createPost: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PostInput"];
            };
        };
        responses: {
            /** @description 成功 */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Post"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    getPost: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                postId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Post"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    updatePost: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                postId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PostInput"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Post"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    deletePost: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                postId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功；204 无正文 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    listComments: {
        parameters: {
            query?: {
                page?: number;
                size?: number;
            };
            header?: never;
            path: {
                postId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["CommentPage"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    createComment: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                postId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CommentInput"];
            };
        };
        responses: {
            /** @description 成功 */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Comment"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    deleteComment: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                commentId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功；204 无正文 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    listConversations: {
        parameters: {
            query?: {
                page?: number;
                size?: number;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ConversationPage"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    openConversation: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ConversationStart"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Conversation"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    getConversation: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                conversationId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Conversation"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    listMessages: {
        parameters: {
            query?: {
                beforeSequence?: number;
                afterSequence?: number;
                throughSequence?: number;
                limit?: number;
            };
            header?: never;
            path: {
                conversationId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MessageWindow"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    sendMessage: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                conversationId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["MessageInput"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Message"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    markConversationRead: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                conversationId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReadPosition"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Conversation"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    listBlocks: {
        parameters: {
            query?: {
                page?: number;
                size?: number;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["BlockPage"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    blockUser: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                userId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功；204 无正文 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    unblockUser: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                userId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功；204 无正文 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    createSocketTicket: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["SocketTicket"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            429: components["responses"]["TooManyRequests"];
            500: components["responses"]["InternalError"];
        };
    };
    connectChatEvents: {
        parameters: {
            query: {
                ticket: string;
            };
            header: {
                "Sec-WebSocket-Protocol": "campus-chat.v1";
            };
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description Switching Protocols；服务端选择 campus-chat.v1 */
            101: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    listPlans: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PlanList"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    listPaymentOptions: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PaymentOptions"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    listOrders: {
        parameters: {
            query?: {
                page?: number;
                size?: number;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["OrderPage"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    createOrder: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["OrderInput"];
            };
        };
        responses: {
            /** @description 成功 */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Order"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
            503: components["responses"]["Unavailable"];
        };
    };
    getOrder: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                orderId: components["schemas"]["OrderId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Order"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    checkoutOrder: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                orderId: components["schemas"]["OrderId"];
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["CheckoutInput"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Checkout"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
            503: components["responses"]["Unavailable"];
        };
    };
    refreshOrder: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                orderId: components["schemas"]["OrderId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Order"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            429: components["responses"]["TooManyRequests"];
            500: components["responses"]["InternalError"];
            503: components["responses"]["Unavailable"];
        };
    };
    closeOrder: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                orderId: components["schemas"]["OrderId"];
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Order"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
            503: components["responses"]["Unavailable"];
        };
    };
    getMyMembership: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MembershipView"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    listDecorations: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["DecorationList"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    setMyDecoration: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["DecorationChoice"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MembershipView"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    listMyReports: {
        parameters: {
            query?: {
                page?: number;
                size?: number;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ReportPage"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    createReport: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReportInput"];
            };
        };
        responses: {
            /** @description 成功 */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Report"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    getMyReport: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                reportId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Report"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    deleteMyReport: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                reportId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    getMyReportMessages: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                reportId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 本次举报所选的全部消息，消息正文不可修改 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ReportedMessages"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    withdrawMyReport: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                reportId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Report"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    listModerationReports: {
        parameters: {
            query?: {
                page?: number;
                size?: number;
                status?: "OPEN" | "RESOLVED" | "REJECTED";
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ReportTargetQueue"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    getReportEvidence: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                reportId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PrivateReportEvidence"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    resolveReport: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                reportId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReportResolution"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PrivateReportEvidence"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    getManagedContent: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                targetType: "POST" | "COMMENT";
                targetId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ManagedContentDetail"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    listContentActions: {
        parameters: {
            query?: {
                page?: number;
                size?: number;
                targetType?: "POST" | "COMMENT";
                targetId?: number;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ContentActivityPage"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    moderateContent: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ContentAction"];
            };
        };
        responses: {
            /** @description 成功 */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Audit"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    listAdminBoards: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["BoardAdminList"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    createBoard: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["BoardCreate"];
            };
        };
        responses: {
            /** @description 成功 */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["BoardAdmin"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    updateBoard: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                boardId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["BoardUpdate"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["BoardAdmin"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    deleteBoard: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                boardId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["BoardDelete"];
            };
        };
        responses: {
            /** @description 已删除 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    listAdminUsers: {
        parameters: {
            query?: {
                page?: number;
                size?: number;
                keyword?: string;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AdminUserPage"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    updateRestriction: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                userId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RestrictionUpdate"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AdminUser"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    updateRoles: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                userId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["RoleUpdate"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AdminUser"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    adjustMembershipExpiry: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                id: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["MembershipExpiryUpdate"];
            };
        };
        responses: {
            /** @description 调整后的会员状态 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["MembershipView"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    listAdminPlans: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PlanList"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    createPlan: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PlanInput"];
            };
        };
        responses: {
            /** @description 成功 */
            201: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Plan"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    updatePlan: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                planId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PlanInput"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["Plan"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    deletePlan: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                planId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["PlanDelete"];
            };
        };
        responses: {
            /** @description 已删除 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    listAdminOrders: {
        parameters: {
            query?: {
                page?: number;
                size?: number;
                buyerId?: number;
                orderId?: components["schemas"]["OrderId"];
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AdminOrderPage"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    listAuditEvents: {
        parameters: {
            query?: {
                page?: number;
                size?: number;
                actorRole?: "ADMINISTRATOR" | "MODERATOR";
                actorName?: string;
                targetType?: "USER" | "BOARD" | "POST" | "COMMENT" | "MESSAGE" | "PLAN";
                reportRelated?: boolean;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["AuditPage"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    receiveAlipayNotification: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/x-www-form-urlencoded": components["schemas"]["AlipayNotification"];
            };
        };
        responses: {
            /** @description 事务成功/重复成功返回 success，验证失败或暂时无法处理返回 failure；小写纯文本，无 JSON 包装。 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "text/plain": "success" | "failure";
                };
            };
            /** @description 处理异常；平台重试，不能应答 success。 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
        };
    };
    receiveWechatPayNotification: {
        parameters: {
            query?: never;
            header: {
                "Wechatpay-Timestamp": string;
                "Wechatpay-Nonce": string;
                "Wechatpay-Serial": string;
                "Wechatpay-Signature": string;
            };
            path?: never;
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["WechatNotification"];
            };
        };
        responses: {
            /** @description 可信通知处理事务已提交，或已幂等处理，无正文。 */
            204: {
                headers: {
                    [name: string]: unknown;
                };
                content?: never;
            };
            /** @description 签名、解密或业务校验失败。 */
            400: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["WechatNotificationFailure"];
                };
            };
            /** @description 保存失败，等待重试。 */
            500: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["WechatNotificationFailure"];
                };
            };
        };
    };
    getReportedTarget: {
        parameters: {
            query?: never;
            header?: never;
            path: {
                targetType: "POST" | "COMMENT";
                targetId: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ReportTargetEvidence"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    resolveReportedTarget: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                targetType: "POST" | "COMMENT";
                targetId: number;
            };
            cookie?: never;
        };
        requestBody: {
            content: {
                "application/json": components["schemas"]["ReportTargetResolution"];
            };
        };
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["ReportTargetEvidence"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            409: components["responses"]["Conflict"];
            500: components["responses"]["InternalError"];
        };
    };
    listSystemNotifications: {
        parameters: {
            query?: {
                page?: number;
                size?: number;
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["SystemNotificationPage"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    getSystemNotificationUnreadCount: {
        parameters: {
            query?: never;
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["SystemNotificationUnread"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
    readSystemNotification: {
        parameters: {
            query?: never;
            header: {
                /** @description 由 /auth/csrf 返回的 token；登录或注销后重新获取。 */
                "X-CSRF-TOKEN": components["parameters"]["CsrfHeader"];
            };
            path: {
                id: number;
            };
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["SystemNotification"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            404: components["responses"]["NotFound"];
            500: components["responses"]["InternalError"];
        };
    };
    listPrivateReports: {
        parameters: {
            query?: {
                page?: number;
                size?: number;
                status?: "OPEN" | "RESOLVED" | "REJECTED";
            };
            header?: never;
            path?: never;
            cookie?: never;
        };
        requestBody?: never;
        responses: {
            /** @description 成功 */
            200: {
                headers: {
                    [name: string]: unknown;
                };
                content: {
                    "application/json": components["schemas"]["PrivateReportPage"];
                };
            };
            400: components["responses"]["BadRequest"];
            401: components["responses"]["Unauthenticated"];
            403: components["responses"]["Forbidden"];
            500: components["responses"]["InternalError"];
        };
    };
}
