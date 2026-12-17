public class Scheduler {

    private CPUProcess[] processes;
    private CircularQueue readyQueue;
    private HistoryStack history;

    private int currentTime;
    private int timeQuantum;

    private boolean[] arrived;

    private ExecutionSegment[] executionSegments;
    private int segmentCount;

    private boolean finished;

    // Constructor
    public Scheduler(CPUProcess[] processes, int timeQuantum) {

        if (processes == null) {
            throw new IllegalArgumentException("Processes cannot be null.");
        }

        if (timeQuantum <= 0) {
            throw new IllegalArgumentException("Time Quantum must be greater than zero.");
        }

        this.processes = processes;
        this.timeQuantum = timeQuantum;

        readyQueue = new CircularQueue(100);
        history = new HistoryStack(500);

        currentTime = 0;

        arrived = new boolean[processes.length];

        executionSegments = new ExecutionSegment[500];
        segmentCount = 0;

        finished = false;
    }

    // Add arrived processes to Ready Queue
    private void addArrivedProcesses() {

        for (int i = 0; i < processes.length; i++) {

            if (!arrived[i]
                    && processes[i].getArrivalTime() <= currentTime
                    && processes[i].getRemainingTime() > 0) {

                readyQueue.enqueue(processes[i]);

                arrived[i] = true;
            }
        }
    }

    // Add execution segment
    private void addSegment(int processId, int startTime,
                            int endTime, boolean idle) {

        if (segmentCount == executionSegments.length) {

            System.out.println("Execution Segments Array is Full!");
            return;
        }

        executionSegments[segmentCount] = new ExecutionSegment(
                processId,
                startTime,
                endTime,
                idle
        );

        segmentCount++;
    }

    // Execute one Round Robin step (one time quantum or one idle jump)
    // Returns true when the simulation is finished.
    public boolean executeNextStep() {

        if (finished) {
            return true;
        }

        // Add processes that have arrived
        addArrivedProcesses();

        // Check if Ready Queue is empty
        if (readyQueue.isEmpty()) {

            boolean allCompleted = true;

            for (int i = 0; i < processes.length; i++) {

                if (processes[i].getRemainingTime() > 0) {
                    allCompleted = false;
                    break;
                }
            }

            // All processes completed
            if (allCompleted) {
                finished = true;
                return true;
            }

            // Find next arrival time
            int nextArrivalTime = Integer.MAX_VALUE;

            for (int i = 0; i < processes.length; i++) {

                if (!arrived[i]
                        && processes[i].getRemainingTime() > 0) {

                    if (processes[i].getArrivalTime() < nextArrivalTime) {
                        nextArrivalTime = processes[i].getArrivalTime();
                    }
                }
            }

            // Safety check
            if (nextArrivalTime == Integer.MAX_VALUE) {
                finished = true;
                return true;
            }

            // CPU Idle
            int idleStart = currentTime;

            System.out.println("CPU is Idle from "
                    + currentTime + " to " + nextArrivalTime);

            addSegment(
                    -1,
                    idleStart,
                    nextArrivalTime,
                    true
            );

            // Jump to next arrival
            currentTime = nextArrivalTime;

            // Add processes after the jump
            addArrivedProcesses();

            return false;
        }

        // Get next process from Ready Queue
        CPUProcess currentProcess = readyQueue.dequeue();

        // Safety check
        if (currentProcess == null) {
            return false;
        }

        // First start time
        if (currentProcess.getFirstStartTime() == -1) {
            currentProcess.setFirstStartTime(currentTime);
        }

        // Determine execution time
        int executionTime;

        if (currentProcess.getRemainingTime() < timeQuantum) {
            executionTime = currentProcess.getRemainingTime();
        } else {
            executionTime = timeQuantum;
        }

        // Save start time
        int startTime = currentTime;

        // Execute process
        System.out.println("\nP" + currentProcess.getProcessId()
                + " is running from "
                + currentTime + " to "
                + (currentTime + executionTime));

        // Update remaining time
        currentProcess.setRemainingTime(
                currentProcess.getRemainingTime() - executionTime
        );

        // Update current time
        currentTime += executionTime;

        // Save execution segment
        addSegment(
                currentProcess.getProcessId(),
                startTime,
                currentTime,
                false
        );

        // Save event in History Stack
        history.push(
                "P" + currentProcess.getProcessId()
                + " executed for " + executionTime + " units"
        );

        // Add processes that arrived during execution
        addArrivedProcesses();

        // Check if process completed
        if (currentProcess.getRemainingTime() == 0) {

            currentProcess.setCompletionTime(currentTime);

            currentProcess.setStatus("Completed");

            history.push(
                    "P" + currentProcess.getProcessId()
                    + " Completed"
            );

            System.out.println(
                    "P" + currentProcess.getProcessId()
                    + " Completed!"
            );

        } else {

            // Process is not completed
            currentProcess.setStatus("Ready");

            readyQueue.enqueue(currentProcess);
        }

        return false;
    }

    // Check whether the simulation has finished
    public boolean isFinished() {
        return finished;
    }

    // Run the complete simulation (keeps the old console behavior)
    public void run() {

        System.out.println("\n===== Round Robin Scheduling =====");

        while (!executeNextStep()) {
            // Keep executing until all processes are completed
        }

        // Display execution segments
        displayExecutionSegments();

        // Display Gantt Chart
        displayGanttChart();

        // Display final results
        displayResults();
    }

    // Display Execution Segments
    public void displayExecutionSegments() {

        System.out.println("\n===== Execution Segments =====");

        for (int i = 0; i < segmentCount; i++) {

            ExecutionSegment segment = executionSegments[i];

            if (segment.isIdle()) {

                System.out.println("Idle: "
                        + segment.getStartTime()
                        + " - "
                        + segment.getEndTime());

            } else {

                System.out.println("P" + segment.getProcessId()
                        + ": "
                        + segment.getStartTime()
                        + " - "
                        + segment.getEndTime());
            }
        }
    }

    // Display Gantt Chart
    public void displayGanttChart() {

        System.out.println("\n===== Gantt Chart =====");

        // Draw top border
        for (int i = 0; i < segmentCount; i++) {

            int duration = executionSegments[i].getEndTime()
                    - executionSegments[i].getStartTime();

            int width = duration * 4;

            for (int j = 0; j < width; j++) {
                System.out.print("-");
            }

            System.out.print("--");
        }

        System.out.println();

        // Draw process names
        for (int i = 0; i < segmentCount; i++) {

            ExecutionSegment segment = executionSegments[i];

            String name;

            if (segment.isIdle()) {
                name = "Idle";
            } else {
                name = "P" + segment.getProcessId();
            }

            int duration = segment.getEndTime()
                    - segment.getStartTime();

            int width = duration * 4;

            int spaces = (width - name.length()) / 2;

            System.out.print("|");

            for (int j = 0; j < spaces; j++) {
                System.out.print(" ");
            }

            System.out.print(name);

            for (int j = 0; j < width - spaces - name.length(); j++) {
                System.out.print(" ");
            }
        }

        System.out.println("|");

        // Draw bottom border
        for (int i = 0; i < segmentCount; i++) {

            int duration = executionSegments[i].getEndTime()
                    - executionSegments[i].getStartTime();

            int width = duration * 4;

            for (int j = 0; j < width; j++) {
                System.out.print("-");
            }

            System.out.print("--");
        }

        System.out.println();

        // Display timeline
        for (int i = 0; i < segmentCount; i++) {

            System.out.print(
                    executionSegments[i].getStartTime()
                    + "\t"
            );
        }

        if (segmentCount > 0) {
            System.out.println(
                    executionSegments[segmentCount - 1].getEndTime()
            );
        }
    }

    // Display Scheduling Results
    public void displayResults() {

        System.out.println("\n===== Scheduling Results =====");

        if (processes.length == 0) {
            System.out.println("No processes to display.");
            return;
        }

        double totalWaitingTime = 0;
        double totalTurnaroundTime = 0;
        double totalResponseTime = 0;

        for (int i = 0; i < processes.length; i++) {

            CPUProcess p = processes[i];

            int turnaroundTime =
                    p.getCompletionTime() - p.getArrivalTime();

            int waitingTime =
                    turnaroundTime - p.getBurstTime();

            int responseTime =
                    p.getFirstStartTime() - p.getArrivalTime();

            totalWaitingTime += waitingTime;
            totalTurnaroundTime += turnaroundTime;
            totalResponseTime += responseTime;

            System.out.println("\nProcess P" + p.getProcessId());

            System.out.println("Completion Time: "
                    + p.getCompletionTime());

            System.out.println("Turnaround Time: "
                    + turnaroundTime);

            System.out.println("Waiting Time: "
                    + waitingTime);

            System.out.println("Response Time: "
                    + responseTime);
        }

        System.out.println("\nAverage Waiting Time: "
                + totalWaitingTime / processes.length);

        System.out.println("Average Turnaround Time: "
                + totalTurnaroundTime / processes.length);

        System.out.println("Average Response Time: "
                + totalResponseTime / processes.length);
    }

    // Getters for Gantt Chart
    public int getSegmentCount() {
        return segmentCount;
    }

    public ExecutionSegment getSegment(int index) {
        return executionSegments[index];
    }

    // Getters for Scheduling Results
    public int getProcessCount() {
        return processes.length;
    }

    public CPUProcess getProcess(int index) {
        return processes[index];
    }

    // Get current simulation time
    public int getCurrentTime() {
        return currentTime;
    }
}
