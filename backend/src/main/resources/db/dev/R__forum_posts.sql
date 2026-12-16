-- Readable examples for the plaza in dev/test only. Leave edits to existing rows intact.
INSERT INTO forum_post (id, author_id, board_id, campus, title, body, created_at, updated_at) VALUES
    (1, 1002, (SELECT id FROM forum_board WHERE code = 'team-up'), 'JIADING',
     '软件工程课程设计，找一位前端伙伴', '我们在做校园自习室预约工具，后端和交互原型都已就绪。每周三下午在图书馆碰面，欢迎熟悉 Vue 的同学加入。',
     '2026-12-14 08:30:00', '2026-12-14 08:30:00'),
    (2, 1003, (SELECT id FROM forum_board WHERE code = 'team-up'), 'SIPING',
     '一起完成城市街区的声音地图', '计划周六沿赤峰路采集环境声，想找对录音或地图可视化感兴趣的同学，一起设计采样路线。',
     '2026-12-14 04:15:00', '2026-12-14 04:15:00'),
    (3, 1001, (SELECT id FROM forum_board WHERE code = 'team-up'), 'JIADING',
     '数据结构复习小组招募', '每周选两个专题，各自准备一道题，见面时交换思路。这周从图的遍历和最短路径开始。',
     '2026-12-13 11:20:00', '2026-12-13 11:20:00'),
    (4, 1003, (SELECT id FROM forum_board WHERE code = 'study'), 'HUXI',
     '高数期末复习，怎么整理错题更有效？', '最近按知识点重做了几套卷子，发现换元积分还是容易出错。大家会单独记录选择换元方式的思路吗？',
     '2026-12-13 06:45:00', '2026-12-13 06:45:00'),
    (5, 1002, (SELECT id FROM forum_board WHERE code = 'campus'), 'HUBEI',
     '校内适合晨跑的路线推荐', '想找一条三公里左右、早上人少的路线，平时在沪北跑步的同学有什么建议？',
     '2026-12-12 01:30:00', '2026-12-12 01:30:00'),
    (6, 1001, (SELECT id FROM forum_board WHERE code = 'events'), 'SIPING',
     '周末校园摄影散步', '周日下午两点在大礼堂前集合，沿路记录冬日校园。手机也可以参加，结束后一起交流作品。',
     '2026-12-12 05:00:00', '2026-12-12 05:00:00')
ON DUPLICATE KEY UPDATE id = forum_post.id;

INSERT INTO forum_comment (id, post_id, author_id, body, created_at, updated_at) VALUES
    (1, 1, 1001, '有移动端的原型吗？', '2026-12-14 09:00:00', '2026-12-14 09:00:00'),
    (2, 1, 1002, '有的，可以一起看看。', '2026-12-14 09:12:00', '2026-12-14 09:12:00'),
    (3, 2, 1002, '我可以带录音设备。', '2026-12-14 06:30:00', '2026-12-14 06:30:00')
ON DUPLICATE KEY UPDATE id = forum_comment.id;
