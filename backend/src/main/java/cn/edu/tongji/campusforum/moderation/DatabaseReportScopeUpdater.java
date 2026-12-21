package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.forum.api.PostMoved;
import cn.edu.tongji.campusforum.moderation.api.ReportScopeUpdater;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(propagation = Propagation.MANDATORY)
public class DatabaseReportScopeUpdater implements ReportScopeUpdater {
    private final ReportMapper reports;
    public DatabaseReportScopeUpdater(ReportMapper reports) { this.reports = reports; }

    @EventListener
    public void onPostMoved(PostMoved event) {
        movePublicContentScope(event.postId(), event.newBoardId());
    }

    @Override
    public void movePublicContentScope(long postId, long newBoardId) {
        reports.moveScope(postId, newBoardId);
    }
}
