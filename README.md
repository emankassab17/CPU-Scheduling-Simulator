
# Nucleus Scheduler - Advanced Command Center

Web GUI for the CPU Scheduling Simulator. The scheduling logic is the original Java code;
only the GUI was replaced.

## Folder structure

```
CPU Scheduling Simulator/
├── CPUProcess.java            (original, unchanged)
├── CircularQueue.java         (original, unchanged)
├── ExecutionSegment.java      (original, unchanged)
├── HistoryStack.java          (original, unchanged)
├── Scheduler.java             (original, unchanged)
├── MainFrame.java             (old Swing GUI, unchanged, only used with --swing)
├── GanttChartPanel.java       (old Swing GUI, unchanged, only used with --swing)
├── Main.java                  (UPDATED: starts the web GUI)
├── WebServer.java             (NEW: HttpServer bridge + REST endpoints)
├── SimulationController.java  (NEW: GUI state, calls Scheduler/CPUProcess)
├── Json.java                  (NEW: tiny JSON writer/parser, no libraries)
├── run.bat / run.sh           (NEW: compile + run)
└── web/
    ├── index.html
    ├── styles.css
    └── app.js
```

## Run

Windows: double-click `run.bat`.
macOS / Linux: `./run.sh`

Manual:

```
cd "CPU Scheduling Simulator"
javac -encoding UTF-8 -d out *.java
java -cp out Main
```

The browser opens at http://localhost:8080. Keep the console open while using the app.

Options: `java -cp out Main --port=9090`, `--no-browser`, or `--swing` for the old Swing window.

## REST endpoints

| Method | Path | Body | Calls |
|---|---|---|---|
| GET | /api/state | | full state |
| POST | /api/process/add | `{"arrival":0,"burst":5}` | new CPUProcess row |
| POST | /api/process/remove | `{"id":2}` | |
| POST | /api/process/clear | | |
| POST | /api/simulate/start | `{"quantum":5}` | `new Scheduler(processes, quantum)` |
| POST | /api/simulate/step | | `Scheduler.executeNextStep()` |
| POST | /api/simulate/run | | `executeNextStep()` until all complete |
| POST | /api/simulate/seek | `{"step":4}` | fresh Scheduler + replay N steps |
| POST | /api/simulate/reset | | |
| POST | /api/history/undo | | seek(step - 1) |
| POST | /api/history/redo | | seek(step + 1) |
| POST | /api/settings | `{"quantum":4}` / `{"algorithm":"RR"}` | |
| POST | /api/compare | | runs Scheduler with several quanta |
| GET | /api/ping | | heartbeat |
=======
# CPU-Scheduling-Simulator
 A Java-based CPU Scheduling Simulator using Queue, Circular Queue, Stack, and Gantt Chart visualization.
>>>>>>> 5521e4b733696e1dcd36538244b259c236260b3b
