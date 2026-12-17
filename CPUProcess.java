public class CPUProcess {

    private int processId;
    private int arrivalTime;
    private int burstTime;
    private int remainingTime;

    private int firstStartTime;
    private int completionTime;

    private String status;

    public CPUProcess(int processId, int arrivalTime, int burstTime) {

        this.processId = processId;
        this.arrivalTime = arrivalTime;
        this.burstTime = burstTime;

        this.remainingTime = burstTime;

        this.firstStartTime = -1;
        this.completionTime = -1;

        this.status = "Waiting";
    }

    public int getProcessId() {
        return processId;
    }

    public int getArrivalTime() {
        return arrivalTime;
    }

    public int getBurstTime() {
        return burstTime;
    }

    public int getRemainingTime() {
        return remainingTime;
    }

    public int getFirstStartTime() {
        return firstStartTime;
    }

    public int getCompletionTime() {
        return completionTime;
    }

    public String getStatus() {
        return status;
    }

    public void setRemainingTime(int remainingTime) {
        this.remainingTime = remainingTime;
    }

    public void setFirstStartTime(int firstStartTime) {
        this.firstStartTime = firstStartTime;
    }

    public void setCompletionTime(int completionTime) {
        this.completionTime = completionTime;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}