public class ExecutionSegment {

    private int processId;
    private int startTime;
    private int endTime;
    private boolean idle;

    public ExecutionSegment(int processId, int startTime, int endTime, boolean idle) {

        this.processId = processId;
        this.startTime = startTime;
        this.endTime = endTime;
        this.idle = idle;
    }

    public int getProcessId() {
        return processId;
    }

    public int getStartTime() {
        return startTime;
    }

    public int getEndTime() {
        return endTime;
    }

    public boolean isIdle() {
        return idle;
    }
}