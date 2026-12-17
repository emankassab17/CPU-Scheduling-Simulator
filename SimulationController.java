import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Web-facing controller. It replaces the state handling that used to live in
 * MainFrame (the Swing GUI) and drives the ORIGINAL backend classes:
 * CPUProcess, Scheduler, ExecutionSegment, CircularQueue and HistoryStack.
 *
 * No scheduling logic lives here: every execution step is performed by
 * Scheduler.executeNextStep(). This class only stores the GUI state
 * (process list, quantum, step counter) and converts backend data to JSON-ready maps.
 */
public class SimulationController {

    /** Scheduler creates its ready queue as new CircularQueue(100). */
    public static final int MAX_PROCESSES = 100;

    /** Scheduler stores at most 500 ExecutionSegment objects. */
    public static final int MAX_SEGMENTS = 500;

    public static final int MIN_QUANTUM = 1;
    public static final int MAX_QUANTUM = 50;

    private static final int STEP_GUARD = 100000;

    private static final PrintStream NULL_STREAM = new PrintStream(new OutputStream() {
        @Override
        public void write(int b) {
        }

        @Override
        public void write(byte[] b, int off, int len) {
        }
    });

    /** Validation error that is shown to the user (replaces JOptionPane messages). */
    public static class ApiException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public ApiException(String message) {
            super(message);
        }
    }

    /** One row of the old "Process Information" table. */
    private static final class ProcessInput {
        final int id;
        final int arrival;
        final int burst;

        ProcessInput(int id, int arrival, int burst) {
            this.id = id;
            this.arrival = arrival;
            this.burst = burst;
        }
    }

    private final List<ProcessInput> inputs = new ArrayList<ProcessInput>();

    private int processCounter = 1;
    private int timeQuantum = 5;

    private Scheduler scheduler;

    private boolean simulationStarted = false;
    private boolean simulationFinished = false;

    private int stepsExecuted = 0;
    private int totalSteps = 0;
    private int totalTime = 0;
    private int maxStepReached = 0;
    private int runId = 0;

    private String statusMessage = "Add processes to start simulation.";

    // ------------------------------------------------------------------
    // Process management (was MainFrame.addProcess / removeProcess / clearAll)
    // ------------------------------------------------------------------

    public synchronized void addProcess(int arrivalTime, int burstTime) {

        if (simulationStarted) {
            throw new ApiException("Please reset the simulation before adding processes!");
        }

        if (arrivalTime < 0 || burstTime <= 0) {
            throw new ApiException("Arrival Time must be >= 0 and Burst Time must be > 0");
        }

        if (inputs.size() >= MAX_PROCESSES) {
            throw new ApiException("The ready queue (CircularQueue) holds at most "
                    + MAX_PROCESSES + " processes.");
        }

        inputs.add(new ProcessInput(processCounter, arrivalTime, burstTime));

        statusMessage = "P" + processCounter + " added (Arrival " + arrivalTime
                + ", Burst " + burstTime + ").";

        processCounter++;
    }

    public synchronized void removeProcess(int processId) {

        if (simulationStarted) {
            throw new ApiException("Please reset the simulation first!");
        }

        for (int i = 0; i < inputs.size(); i++) {
            if (inputs.get(i).id == processId) {
                inputs.remove(i);
                statusMessage = "P" + processId + " removed.";
                return;
            }
        }

        throw new ApiException("Please select a process first!");
    }

    public synchronized void clearAll() {

        resetSimulation();

        inputs.clear();
        processCounter = 1;

        statusMessage = "All data cleared.";
    }

    // ------------------------------------------------------------------
    // Settings
    // ------------------------------------------------------------------

    public synchronized void setQuantum(int quantum) {

        if (quantum == timeQuantum) {
            return;
        }

        if (simulationStarted) {
            throw new ApiException("Reset the simulation before changing the Time Quantum.");
        }

        if (quantum < MIN_QUANTUM) {
            throw new ApiException("Time Quantum must be greater than zero!");
        }

        if (quantum > MAX_QUANTUM) {
            throw new ApiException("Time Quantum must be at most " + MAX_QUANTUM + ".");
        }

        timeQuantum = quantum;
        statusMessage = "Time Quantum set to " + quantum + ".";
    }

    public synchronized void setAlgorithm(String algorithm) {

        String normalized = algorithm == null ? "" : algorithm.trim().toUpperCase();

        if (normalized.equals("RR") || normalized.equals("ROUND ROBIN")
                || normalized.equals("ROUND_ROBIN")) {
            return;
        }

        throw new ApiException(algorithm + " is not implemented in the Java backend. "
                + "Scheduler.java provides Round Robin only.");
    }

    // ------------------------------------------------------------------
    // Simulation (was MainFrame.startSimulation / nextStep / resetSimulation)
    // ------------------------------------------------------------------

    public synchronized void startSimulation(Integer quantumOrNull) {

        if (simulationStarted) {
            throw new ApiException("The simulation is already running. Reset it first.");
        }

        if (inputs.isEmpty()) {
            throw new ApiException("Please add at least one process!");
        }

        if (quantumOrNull != null) {
            setQuantum(quantumOrNull.intValue());
        }

        if (timeQuantum <= 0) {
            throw new ApiException("Time Quantum must be greater than zero!");
        }

        final Scheduler preview = new Scheduler(buildProcesses(), timeQuantum);
        final int[] previewSteps = new int[1];

        silently(new Runnable() {
            @Override
            public void run() {
                previewSteps[0] = runToCompletion(preview);
            }
        });

        totalSteps = previewSteps[0];
        totalTime = preview.getCurrentTime();

        scheduler = new Scheduler(buildProcesses(), timeQuantum);

        simulationStarted = true;
        simulationFinished = false;

        stepsExecuted = 0;
        maxStepReached = 0;
        runId++;

        statusMessage = "Simulation started. Press Next Step to execute.";
    }

    public synchronized void nextStep() {

        requireStarted();

        if (simulationFinished) {
            statusMessage = "Simulation Completed!";
            return;
        }

        scheduler.executeNextStep();

        stepsExecuted++;

        if (stepsExecuted > maxStepReached) {
            maxStepReached = stepsExecuted;
        }

        refreshFinishedFlag();
    }

    public synchronized void runToEnd() {

        requireStarted();

        int guard = 0;

        while (!simulationFinished && guard < STEP_GUARD) {
            nextStep();
            guard++;
        }
    }

    public synchronized void resetSimulation() {

        scheduler = null;

        simulationStarted = false;
        simulationFinished = false;

        stepsExecuted = 0;
        totalSteps = 0;
        totalTime = 0;
        maxStepReached = 0;

        statusMessage = "Simulation reset. Press Start Simulation to begin again.";
    }

    /**
     * Moves the simulation to an exact step by rebuilding a fresh Scheduler
     * and replaying executeNextStep() the requested number of times.
     * Round Robin is deterministic, so this gives the exact backend state for that step.
     */
    public synchronized void seek(int targetStep) {

        requireStarted();

        final int target = Math.max(0, Math.min(targetStep, totalSteps));

        final Scheduler rebuilt = new Scheduler(buildProcesses(), timeQuantum);

        silently(new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < target; i++) {
                    if (allCompleted(rebuilt)) {
                        break;
                    }
                    rebuilt.executeNextStep();
                }
            }
        });

        scheduler = rebuilt;
        stepsExecuted = target;

        if (stepsExecuted > maxStepReached) {
            maxStepReached = stepsExecuted;
        }

        refreshFinishedFlag();

        if (target == 0) {
            statusMessage = "Rewound to t=0. Press Next Step to execute.";
        }
    }

    public synchronized void undo() {

        requireStarted();

        if (stepsExecuted == 0) {
            throw new ApiException("Nothing to undo. The simulation is at its first step.");
        }

        seek(stepsExecuted - 1);
    }

    public synchronized void redo() {

        requireStarted();

        if (stepsExecuted >= maxStepReached) {
            throw new ApiException("Nothing to redo.");
        }

        seek(stepsExecuted + 1);
    }

    /**
     * Runs the real Scheduler on copies of the current processes for several
     * time quanta and returns the metrics for each run.
     */
    public synchronized Map<String, Object> compareQuanta() {

        if (inputs.isEmpty()) {
            throw new ApiException("Please add at least one process!");
        }

        int maxBurst = 1;
        for (ProcessInput input : inputs) {
            maxBurst = Math.max(maxBurst, input.burst);
        }

        int[] candidates = {1, 2, 3, 4, 5, 6, 8, 10, 12, 15, 20, 25, 30, 40, 50};

        TreeSet<Integer> quanta = new TreeSet<Integer>();
        int limit = Math.min(MAX_QUANTUM, Math.max(maxBurst, timeQuantum));

        for (int q : candidates) {
            if (q <= limit) {
                quanta.add(q);
            }
        }
        quanta.add(timeQuantum);
        quanta.add(Math.min(MAX_QUANTUM, maxBurst));

        while (quanta.size() > 12) {
            Integer toDrop = null;
            for (Integer q : quanta) {
                if (q != timeQuantum && q != 1 && q != Math.min(MAX_QUANTUM, maxBurst)) {
                    toDrop = q;
                }
            }
            if (toDrop == null) {
                break;
            }
            quanta.remove(toDrop);
        }

        final List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        int bestQuantum = timeQuantum;
        double bestWaiting = Double.MAX_VALUE;

        for (final Integer q : quanta) {

            final Scheduler trial = new Scheduler(buildProcesses(), q.intValue());

            silently(new Runnable() {
                @Override
                public void run() {
                    runToCompletion(trial);
                }
            });

            Map<String, Object> metrics = computeMetrics(trial, buildSegmentInfo(trial));

            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("quantum", q);
            row.put("avgWaiting", metrics.get("avgWaiting"));
            row.put("avgTurnaround", metrics.get("avgTurnaround"));
            row.put("avgResponse", metrics.get("avgResponse"));
            row.put("contextSwitches", metrics.get("contextSwitches"));
            row.put("cpuUtilization", metrics.get("cpuUtilization"));
            row.put("makespan", trial.getCurrentTime());
            row.put("segments", trial.getSegmentCount());
            rows.add(row);

            Object waitingValue = metrics.get("avgWaiting");
            double waiting = waitingValue == null ? Double.MAX_VALUE : ((Number) waitingValue).doubleValue();

            if (waiting < bestWaiting) {
                bestWaiting = waiting;
                bestQuantum = q.intValue();
            }
        }

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("algorithm", "RR");
        result.put("algorithmName", "Round Robin");
        result.put("currentQuantum", timeQuantum);
        result.put("bestQuantum", bestQuantum);
        result.put("rows", rows);
        return result;
    }

    // ------------------------------------------------------------------
    // State snapshot for the web UI
    // ------------------------------------------------------------------

    public synchronized Map<String, Object> getState() {

        Map<String, Object> state = new LinkedHashMap<String, Object>();

        state.put("algorithm", "RR");
        state.put("algorithmName", "Round Robin");
        state.put("supportedAlgorithms", Collections.singletonList("RR"));
        state.put("quantum", timeQuantum);
        state.put("minQuantum", MIN_QUANTUM);
        state.put("maxQuantum", MAX_QUANTUM);
        state.put("maxProcesses", MAX_PROCESSES);

        state.put("started", simulationStarted);
        state.put("finished", simulationFinished);
        state.put("runId", runId);

        state.put("step", stepsExecuted);
        state.put("totalSteps", totalSteps);
        state.put("totalTime", totalTime);
        state.put("currentTime", scheduler == null ? 0 : scheduler.getCurrentTime());

        state.put("canUndo", simulationStarted && stepsExecuted > 0);
        state.put("canRedo", simulationStarted && stepsExecuted < maxStepReached);

        state.put("message", statusMessage);
        state.put("warning", simulationStarted && totalSteps > MAX_SEGMENTS
                ? "Scheduler stores at most " + MAX_SEGMENTS
                + " execution segments, so the Gantt chart shows the first " + MAX_SEGMENTS + "."
                : null);

        if (scheduler == null) {
            fillIdleState(state);
        } else {
            fillRunningState(state);
        }

        return state;
    }

    private void fillIdleState(Map<String, Object> state) {

        List<Map<String, Object>> processes = new ArrayList<Map<String, Object>>();

        for (ProcessInput input : inputs) {

            Map<String, Object> p = new LinkedHashMap<String, Object>();
            p.put("id", input.id);
            p.put("name", "P" + input.id);
            p.put("arrival", input.arrival);
            p.put("burst", input.burst);
            p.put("remaining", input.burst);
            p.put("firstStart", null);
            p.put("completion", null);
            p.put("turnaround", null);
            p.put("waiting", null);
            p.put("response", null);
            p.put("status", "Waiting");
            p.put("displayStatus", "Waiting");
            p.put("arrived", false);
            p.put("progress", Collections.singletonList(input.burst));
            processes.add(p);
        }

        state.put("processes", processes);
        state.put("segments", new ArrayList<Object>());
        state.put("readyQueue", new ArrayList<Object>());
        state.put("runningId", null);
        state.put("metrics", emptyMetrics(inputs.size()));
        state.put("historyStack", new ArrayList<Object>());
        state.put("summary", null);

        List<Map<String, Object>> log = new ArrayList<Map<String, Object>>();
        if (inputs.isEmpty()) {
            log.add(logEntry(null, "Engine online. Add processes to begin.", "info"));
        } else {
            log.add(logEntry(null, inputs.size() + " process(es) loaded. Press Start Simulation.", "info"));
        }
        state.put("log", log);
    }

    private void fillRunningState(Map<String, Object> state) {

        List<Map<String, Object>> segments = buildSegmentInfo(scheduler);
        int currentTime = scheduler.getCurrentTime();

        Integer runningId = null;

        if (!simulationFinished && !segments.isEmpty()) {
            Map<String, Object> last = segments.get(segments.size() - 1);
            if (!((Boolean) last.get("idle"))) {
                int pid = ((Integer) last.get("pid")).intValue();
                CPUProcess p = findProcess(scheduler, pid);
                if (p != null && p.getCompletionTime() == -1) {
                    runningId = pid;
                }
            }
        }

        List<Map<String, Object>> processes = new ArrayList<Map<String, Object>>();

        for (int i = 0; i < scheduler.getProcessCount(); i++) {

            CPUProcess cp = scheduler.getProcess(i);

            Map<String, Object> p = new LinkedHashMap<String, Object>();
            p.put("id", cp.getProcessId());
            p.put("name", "P" + cp.getProcessId());
            p.put("arrival", cp.getArrivalTime());
            p.put("burst", cp.getBurstTime());
            p.put("remaining", cp.getRemainingTime());
            p.put("firstStart", cp.getFirstStartTime() == -1 ? null : Integer.valueOf(cp.getFirstStartTime()));

            if (cp.getCompletionTime() != -1) {
                int turnaround = cp.getCompletionTime() - cp.getArrivalTime();
                int waiting = turnaround - cp.getBurstTime();
                int response = cp.getFirstStartTime() - cp.getArrivalTime();
                p.put("completion", cp.getCompletionTime());
                p.put("turnaround", turnaround);
                p.put("waiting", waiting);
                p.put("response", response);
            } else {
                p.put("completion", null);
                p.put("turnaround", null);
                p.put("waiting", null);
                p.put("response", cp.getFirstStartTime() == -1
                        ? null
                        : Integer.valueOf(cp.getFirstStartTime() - cp.getArrivalTime()));
            }

            String displayStatus;
            if (cp.getCompletionTime() != -1) {
                displayStatus = "Completed";
            } else if (runningId != null && runningId.intValue() == cp.getProcessId()) {
                displayStatus = "Running";
            } else if ("Ready".equals(cp.getStatus())) {
                displayStatus = "Ready";
            } else {
                displayStatus = "Waiting";
            }

            p.put("status", cp.getStatus());
            p.put("displayStatus", displayStatus);
            p.put("arrived", cp.getArrivalTime() <= currentTime);
            p.put("progress", buildProgressSeries(cp, segments));
            processes.add(p);
        }

        Map<String, Object> metrics = computeMetrics(scheduler, segments);

        state.put("processes", processes);
        state.put("segments", segments);
        state.put("readyQueue", readReadyQueue(scheduler));
        state.put("runningId", runningId);
        state.put("metrics", metrics);
        state.put("historyStack", readHistoryStack(scheduler));
        state.put("log", buildLog(scheduler, segments));

        if (simulationFinished) {
            state.put("summary", buildSummary(scheduler, metrics));
        } else {
            state.put("summary", null);
        }
    }

    // ------------------------------------------------------------------
    // Helpers that read the backend (no scheduling logic)
    // ------------------------------------------------------------------

    private CPUProcess[] buildProcesses() {

        CPUProcess[] processes = new CPUProcess[inputs.size()];

        for (int i = 0; i < inputs.size(); i++) {
            ProcessInput input = inputs.get(i);
            processes[i] = new CPUProcess(input.id, input.arrival, input.burst);
        }

        return processes;
    }

    private void requireStarted() {
        if (!simulationStarted || scheduler == null) {
            throw new ApiException("Press Start Simulation first.");
        }
    }

    private void refreshFinishedFlag() {

        simulationFinished = allCompleted(scheduler);

        if (simulationFinished) {
            statusMessage = "Simulation Completed!";
        } else {
            statusMessage = "Current CPU Time: " + scheduler.getCurrentTime()
                    + " | Press Next Step to continue.";
        }
    }

    private static boolean allCompleted(Scheduler s) {

        for (int i = 0; i < s.getProcessCount(); i++) {
            if (s.getProcess(i).getCompletionTime() == -1) {
                return false;
            }
        }

        return true;
    }

    private static int runToCompletion(Scheduler s) {

        int steps = 0;

        while (!allCompleted(s) && steps < STEP_GUARD) {
            s.executeNextStep();
            steps++;
        }

        return steps;
    }

    private static void silently(Runnable action) {

        PrintStream original = System.out;
        System.setOut(NULL_STREAM);

        try {
            action.run();
        } finally {
            System.setOut(original);
        }
    }

    private static CPUProcess findProcess(Scheduler s, int pid) {

        for (int i = 0; i < s.getProcessCount(); i++) {
            if (s.getProcess(i).getProcessId() == pid) {
                return s.getProcess(i);
            }
        }

        return null;
    }

    private static List<Map<String, Object>> buildSegmentInfo(Scheduler s) {

        Map<Integer, Integer> remaining = new HashMap<Integer, Integer>();

        for (int i = 0; i < s.getProcessCount(); i++) {
            CPUProcess p = s.getProcess(i);
            remaining.put(p.getProcessId(), p.getBurstTime());
        }

        List<Map<String, Object>> segments = new ArrayList<Map<String, Object>>();

        for (int i = 0; i < s.getSegmentCount(); i++) {

            ExecutionSegment segment = s.getSegment(i);

            if (segment == null) {
                continue;
            }

            int duration = segment.getEndTime() - segment.getStartTime();

            Map<String, Object> info = new LinkedHashMap<String, Object>();
            info.put("index", segments.size());
            info.put("pid", segment.getProcessId());
            info.put("name", segment.isIdle() ? "Idle" : "P" + segment.getProcessId());
            info.put("start", segment.getStartTime());
            info.put("end", segment.getEndTime());
            info.put("duration", duration);
            info.put("idle", segment.isIdle());

            if (segment.isIdle()) {
                info.put("remainingAfter", null);
                info.put("completion", null);
                info.put("preempted", false);
            } else {
                Integer before = remaining.get(segment.getProcessId());
                int after = (before == null ? 0 : before.intValue()) - duration;
                remaining.put(segment.getProcessId(), after);

                CPUProcess owner = findProcess(s, segment.getProcessId());
                Integer completion = owner == null || owner.getCompletionTime() == -1
                        ? null
                        : Integer.valueOf(owner.getCompletionTime());

                info.put("remainingAfter", after);
                info.put("completion", completion);
                info.put("preempted", after > 0);
            }

            segments.add(info);
        }

        return segments;
    }

    private static List<Integer> buildProgressSeries(CPUProcess process, List<Map<String, Object>> segments) {

        List<Integer> series = new ArrayList<Integer>();
        int remaining = process.getBurstTime();
        series.add(remaining);

        for (Map<String, Object> segment : segments) {
            if (!((Boolean) segment.get("idle"))
                    && ((Integer) segment.get("pid")).intValue() == process.getProcessId()) {
                remaining = ((Integer) segment.get("remainingAfter")).intValue();
            }
            series.add(remaining);
        }

        return series;
    }

    private static Map<String, Object> emptyMetrics(int total) {

        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("completed", 0);
        m.put("total", total);
        m.put("avgWaiting", null);
        m.put("avgTurnaround", null);
        m.put("avgResponse", null);
        m.put("cpuUtilization", null);
        m.put("busyTime", 0);
        m.put("idleTime", 0);
        m.put("contextSwitches", 0);
        m.put("maxWaiting", null);
        m.put("waitingSeries", new ArrayList<Object>());
        m.put("turnaroundSeries", new ArrayList<Object>());
        m.put("utilizationSeries", new ArrayList<Object>());
        return m;
    }

    private static Map<String, Object> computeMetrics(Scheduler s, List<Map<String, Object>> segments) {

        int total = s.getProcessCount();
        int completed = 0;
        int started = 0;

        double totalWaiting = 0;
        double totalTurnaround = 0;
        double totalResponse = 0;
        int maxWaiting = 0;

        for (int i = 0; i < total; i++) {

            CPUProcess p = s.getProcess(i);

            if (p.getFirstStartTime() != -1) {
                started++;
                totalResponse += p.getFirstStartTime() - p.getArrivalTime();
            }

            if (p.getCompletionTime() != -1) {
                int turnaround = p.getCompletionTime() - p.getArrivalTime();
                int waiting = turnaround - p.getBurstTime();
                completed++;
                totalTurnaround += turnaround;
                totalWaiting += waiting;
                maxWaiting = Math.max(maxWaiting, waiting);
            }
        }

        int busy = 0;
        int idle = 0;
        int switches = 0;
        Integer lastPid = null;

        List<Double> waitingSeries = new ArrayList<Double>();
        List<Double> turnaroundSeries = new ArrayList<Double>();
        List<Double> utilizationSeries = new ArrayList<Double>();

        for (Map<String, Object> segment : segments) {

            int duration = ((Integer) segment.get("duration")).intValue();
            int end = ((Integer) segment.get("end")).intValue();

            if ((Boolean) segment.get("idle")) {
                idle += duration;
            } else {
                busy += duration;
                int pid = ((Integer) segment.get("pid")).intValue();
                if (lastPid != null && lastPid.intValue() != pid) {
                    switches++;
                }
                lastPid = pid;
            }

            double sumWaiting = 0;
            double sumTurnaround = 0;
            int done = 0;

            for (int i = 0; i < total; i++) {
                CPUProcess p = s.getProcess(i);
                if (p.getCompletionTime() != -1 && p.getCompletionTime() <= end) {
                    int turnaround = p.getCompletionTime() - p.getArrivalTime();
                    sumTurnaround += turnaround;
                    sumWaiting += turnaround - p.getBurstTime();
                    done++;
                }
            }

            waitingSeries.add(done == 0 ? 0.0 : sumWaiting / done);
            turnaroundSeries.add(done == 0 ? 0.0 : sumTurnaround / done);
            utilizationSeries.add(end == 0 ? 0.0 : (busy * 100.0) / end);
        }

        int currentTime = s.getCurrentTime();

        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("completed", completed);
        m.put("total", total);
        m.put("avgWaiting", completed == 0 ? null : Double.valueOf(totalWaiting / completed));
        m.put("avgTurnaround", completed == 0 ? null : Double.valueOf(totalTurnaround / completed));
        m.put("avgResponse", started == 0 ? null : Double.valueOf(totalResponse / started));
        m.put("cpuUtilization", currentTime == 0 ? null : Double.valueOf((busy * 100.0) / currentTime));
        m.put("busyTime", busy);
        m.put("idleTime", idle);
        m.put("contextSwitches", switches);
        m.put("maxWaiting", completed == 0 ? null : Integer.valueOf(maxWaiting));
        m.put("waitingSeries", waitingSeries);
        m.put("turnaroundSeries", turnaroundSeries);
        m.put("utilizationSeries", utilizationSeries);
        return m;
    }

    private Map<String, Object> buildSummary(Scheduler s, Map<String, Object> metrics) {

        Object utilValue = metrics.get("cpuUtilization");
        double utilization = utilValue == null ? 0 : ((Number) utilValue).doubleValue();

        String efficiency;
        if (utilization >= 90) {
            efficiency = "Optimal";
        } else if (utilization >= 70) {
            efficiency = "Good";
        } else {
            efficiency = "CPU idle " + Math.round(100 - utilization) + "% of the time";
        }

        String starvation = allCompleted(s) ? "No Starvation" : "Unfinished processes";

        Map<String, Object> summary = new LinkedHashMap<String, Object>();
        summary.put("label", "RR-" + timeQuantum);
        summary.put("avgWaiting", metrics.get("avgWaiting"));
        summary.put("avgTurnaround", metrics.get("avgTurnaround"));
        summary.put("avgResponse", metrics.get("avgResponse"));
        summary.put("cpuUtilization", metrics.get("cpuUtilization"));
        summary.put("makespan", s.getCurrentTime());
        summary.put("verdict", efficiency + ", " + starvation);
        return summary;
    }

    private List<Map<String, Object>> buildLog(Scheduler s, List<Map<String, Object>> segments) {

        List<Object[]> events = new ArrayList<Object[]>();
        int currentTime = s.getCurrentTime();
        int order = 0;

        for (int i = 0; i < s.getProcessCount(); i++) {
            CPUProcess p = s.getProcess(i);
            if (p.getArrivalTime() <= currentTime) {
                events.add(new Object[]{p.getArrivalTime(), 0, order++,
                        "P" + p.getProcessId() + " arrived (burst=" + p.getBurstTime() + ")", "arrive"});
            }
        }

        for (int i = 0; i < segments.size(); i++) {

            Map<String, Object> seg = segments.get(i);
            int start = ((Integer) seg.get("start")).intValue();
            int end = ((Integer) seg.get("end")).intValue();
            String name = (String) seg.get("name");

            if ((Boolean) seg.get("idle")) {
                events.add(new Object[]{start, 2, order++, "CPU idle until t=" + end, "idle"});
                continue;
            }

            events.add(new Object[]{start, 2, order++, name + " dispatched to CPU (runs to t=" + end + ")", "run"});

            int remainingAfter = ((Integer) seg.get("remainingAfter")).intValue();

            if (remainingAfter == 0) {
                events.add(new Object[]{end, 1, order++, name + " completed", "done"});
                continue;
            }

            Map<String, Object> next = i + 1 < segments.size() ? segments.get(i + 1) : null;

            if (next == null) {
                events.add(new Object[]{end, 1, order++,
                        name + " quantum expired, back to ready queue (remaining=" + remainingAfter + ")", "preempt"});
            } else if (!((Boolean) next.get("idle"))
                    && !((Integer) next.get("pid")).equals(seg.get("pid"))) {
                events.add(new Object[]{end, 1, order++,
                        name + " preempted by " + next.get("name") + " (remaining=" + remainingAfter + ")", "preempt"});
            } else {
                events.add(new Object[]{end, 1, order++,
                        name + " quantum expired, continues (remaining=" + remainingAfter + ")", "preempt"});
            }
        }

        Collections.sort(events, (a, b) -> {
            int byTime = Integer.compare((Integer) a[0], (Integer) b[0]);
            if (byTime != 0) {
                return byTime;
            }
            int byKind = Integer.compare((Integer) a[1], (Integer) b[1]);
            if (byKind != 0) {
                return byKind;
            }
            return Integer.compare((Integer) a[2], (Integer) b[2]);
        });

        List<Map<String, Object>> log = new ArrayList<Map<String, Object>>();
        log.add(logEntry(null, "Round Robin started, q=" + timeQuantum + ", "
                + s.getProcessCount() + " process(es)", "info"));

        for (Object[] e : events) {
            log.add(logEntry((Integer) e[0], (String) e[3], (String) e[4]));
        }

        if (simulationFinished) {
            log.add(logEntry(currentTime, "All processes completed", "info"));
        }

        return log;
    }

    private static Map<String, Object> logEntry(Integer time, String text, String kind) {

        Map<String, Object> entry = new LinkedHashMap<String, Object>();
        entry.put("t", time);
        entry.put("text", text);
        entry.put("kind", kind);
        return entry;
    }

    /**
     * Reads the Scheduler's private CircularQueue (read-only, via reflection)
     * so the UI can show the real ready queue without modifying Scheduler.java.
     */
    private static List<Integer> readReadyQueue(Scheduler s) {

        List<Integer> ids = new ArrayList<Integer>();

        try {
            Field queueField = Scheduler.class.getDeclaredField("readyQueue");
            queueField.setAccessible(true);
            CircularQueue queue = (CircularQueue) queueField.get(s);

            if (queue == null) {
                return ids;
            }

            Field arrayField = CircularQueue.class.getDeclaredField("queue");
            Field frontField = CircularQueue.class.getDeclaredField("front");
            Field capacityField = CircularQueue.class.getDeclaredField("capacity");
            arrayField.setAccessible(true);
            frontField.setAccessible(true);
            capacityField.setAccessible(true);

            CPUProcess[] array = (CPUProcess[]) arrayField.get(queue);
            int front = frontField.getInt(queue);
            int capacity = capacityField.getInt(queue);

            for (int i = 0; i < queue.size(); i++) {
                CPUProcess p = array[(front + i) % capacity];
                if (p != null) {
                    ids.add(p.getProcessId());
                }
            }

        } catch (ReflectiveOperationException | RuntimeException e) {
            ids.clear();
        }

        return ids;
    }

    /**
     * Reads the Scheduler's private HistoryStack (read-only, via reflection).
     * Returned newest first, exactly like HistoryStack.display().
     */
    private static List<String> readHistoryStack(Scheduler s) {

        List<String> items = new ArrayList<String>();

        try {
            Field historyField = Scheduler.class.getDeclaredField("history");
            historyField.setAccessible(true);
            HistoryStack history = (HistoryStack) historyField.get(s);

            if (history == null) {
                return items;
            }

            Field stackField = HistoryStack.class.getDeclaredField("stack");
            stackField.setAccessible(true);
            String[] stack = (String[]) stackField.get(history);

            for (int i = history.size() - 1; i >= 0; i--) {
                items.add(stack[i]);
            }

        } catch (ReflectiveOperationException | RuntimeException e) {
            items.clear();
        }

        return items;
    }
}
