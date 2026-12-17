import javax.swing.*;
import java.awt.*;

public class GanttChartPanel extends JPanel {

    private Scheduler scheduler;

    public GanttChartPanel() {

        setBackground(Color.WHITE);

        setBorder(
                BorderFactory.createTitledBorder("Gantt Chart")
        );

        setPreferredSize(new Dimension(900, 180));
    }

    public void setScheduler(Scheduler scheduler) {

        this.scheduler = scheduler;

        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {

        super.paintComponent(g);

        if (scheduler == null) {
            return;
        }

        Graphics2D g2 = (Graphics2D) g;

        int x = 40;
        int y = 55;

        int height = 45;
        int scale = 35;

        g2.setFont(new Font("Arial", Font.BOLD, 13));

        for (int i = 0; i < scheduler.getSegmentCount(); i++) {

            ExecutionSegment segment = scheduler.getSegment(i);

            int duration = segment.getEndTime()
                    - segment.getStartTime();

            int width = duration * scale;

            String name;

            if (segment.isIdle()) {

                name = "Idle";

                g2.setColor(Color.LIGHT_GRAY);

            } else {

                name = "P" + segment.getProcessId();

                // Different color for each process
                if (segment.getProcessId() % 3 == 1) {
                    g2.setColor(new Color(100, 149, 237));
                } else if (segment.getProcessId() % 3 == 2) {
                    g2.setColor(new Color(100, 200, 150));
                } else {
                    g2.setColor(new Color(255, 190, 100));
                }
            }

            // Draw segment
            g2.fillRect(x, y, width, height);

            g2.setColor(Color.BLACK);

            g2.drawRect(x, y, width, height);

            // Process name
            FontMetrics fm = g2.getFontMetrics();

            int textX = x + (width - fm.stringWidth(name)) / 2;

            int textY = y + (height + fm.getAscent()) / 2 - 3;

            g2.drawString(name, textX, textY);

            // Start time
            g2.drawString(
                    String.valueOf(segment.getStartTime()),
                    x - 5,
                    y + height + 20
            );

            x += width;
        }

        // Last ending time
        ExecutionSegment lastSegment =
                scheduler.getSegment(scheduler.getSegmentCount() - 1);

        g2.drawString(
                String.valueOf(lastSegment.getEndTime()),
                x - 5,
                y + height + 20
        );
    }
}
