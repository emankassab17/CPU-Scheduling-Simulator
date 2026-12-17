
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;

public class MainFrame extends JFrame {

    private JTextField arrivalField;
    private JTextField burstField;
    private JTextField quantumField;

    private JTable processTable;
    private DefaultTableModel tableModel;

    private JTable resultsTable;
    private DefaultTableModel resultsModel;

    private GanttChartPanel ganttPanel;

    private JLabel averageLabel;
    private JLabel statusLabel;

    private JButton startButton;
    private JButton nextButton;
    private JButton resetButton;

    private int processCounter = 1;

    private Scheduler scheduler;

    private boolean simulationStarted = false;
    private boolean simulationFinished = false;

    public MainFrame() {

        setTitle("CPU Scheduling Simulator");
        setSize(1100, 800);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);

        JPanel mainPanel = new JPanel(new BorderLayout(10, 10));

        mainPanel.setBackground(new Color(240, 242, 245));

        mainPanel.setBorder(
                BorderFactory.createEmptyBorder(15, 20, 15, 20)
        );

        // Header
        JLabel title = new JLabel(
                "CPU Scheduling Simulator",
                SwingConstants.CENTER
        );

        title.setFont(new Font("Arial", Font.BOLD, 28));
        title.setForeground(new Color(35, 50, 80));

        mainPanel.add(title, BorderLayout.NORTH);

        // Input Panel
        JPanel inputPanel = new JPanel(new GridLayout(2, 4, 10, 10));

        inputPanel.setBorder(
                BorderFactory.createTitledBorder("Process Information")
        );

        inputPanel.add(new JLabel("Arrival Time:"));
        inputPanel.add(new JLabel("Burst Time:"));
        inputPanel.add(new JLabel("Time Quantum:"));
        inputPanel.add(new JLabel(""));

        arrivalField = new JTextField();
        burstField = new JTextField();
        quantumField = new JTextField();

        inputPanel.add(arrivalField);
        inputPanel.add(burstField);
        inputPanel.add(quantumField);

        JButton addButton = new JButton("Add Process");

        inputPanel.add(addButton);

        // Process Table
        String[] columns = {
                "Process ID",
                "Arrival Time",
                "Burst Time"
        };

        tableModel = new DefaultTableModel(columns, 0);

        processTable = new JTable(tableModel);

        JScrollPane processScrollPane =
                new JScrollPane(processTable);

        // Gantt Chart
        ganttPanel = new GanttChartPanel();

        // Results Table
        String[] resultColumns = {
                "Process",
                "Status",
                "Remaining",
                "Completion",
                "Turnaround",
                "Waiting",
                "Response"
        };

        resultsModel = new DefaultTableModel(resultColumns, 0);

        resultsTable = new JTable(resultsModel);

        JScrollPane resultsScrollPane =
                new JScrollPane(resultsTable);

        resultsScrollPane.setPreferredSize(
                new Dimension(950, 130)
        );

        JPanel resultsPanel = new JPanel(new BorderLayout());

        resultsPanel.setBorder(
                BorderFactory.createTitledBorder("Scheduling Results")
        );

        resultsPanel.add(
                resultsScrollPane,
                BorderLayout.CENTER
        );

        averageLabel = new JLabel(
                "Average Statistics will appear after simulation."
        );

        averageLabel.setBorder(
                BorderFactory.createEmptyBorder(10, 5, 10, 5)
        );

        resultsPanel.add(averageLabel, BorderLayout.SOUTH);

        // Output Panel
        JPanel outputPanel = new JPanel();

        outputPanel.setLayout(
                new BoxLayout(outputPanel, BoxLayout.Y_AXIS)
        );

        outputPanel.add(ganttPanel);
        outputPanel.add(resultsPanel);

        // Center Panel
        JPanel centerPanel = new JPanel(new BorderLayout(10, 10));

        centerPanel.add(inputPanel, BorderLayout.NORTH);
        centerPanel.add(processScrollPane, BorderLayout.CENTER);
        centerPanel.add(outputPanel, BorderLayout.SOUTH);

        mainPanel.add(centerPanel, BorderLayout.CENTER);

        // Control Buttons
        JPanel buttonPanel = new JPanel(new FlowLayout());

        startButton = new JButton("Start Simulation");
        nextButton = new JButton("Next Step");
        resetButton = new JButton("Reset");

        JButton removeButton = new JButton("Remove Process");
        JButton clearButton = new JButton("Clear All");

        nextButton.setEnabled(false);
        resetButton.setEnabled(false);

        buttonPanel.add(startButton);
        buttonPanel.add(nextButton);
        buttonPanel.add(resetButton);
        buttonPanel.add(removeButton);
        buttonPanel.add(clearButton);

        // Status Label
        statusLabel = new JLabel("Add processes to start simulation.");

        statusLabel.setHorizontalAlignment(SwingConstants.CENTER);

        JPanel bottomPanel = new JPanel(new BorderLayout());

        bottomPanel.add(statusLabel, BorderLayout.NORTH);
        bottomPanel.add(buttonPanel, BorderLayout.SOUTH);

        mainPanel.add(bottomPanel, BorderLayout.SOUTH);

        // Button Actions
        addButton.addActionListener(e -> addProcess());

        startButton.addActionListener(e -> startSimulation());

        nextButton.addActionListener(e -> nextStep());

        resetButton.addActionListener(e -> resetSimulation());

        removeButton.addActionListener(e -> removeProcess());

        clearButton.addActionListener(e -> clearAll());

        add(mainPanel);

        setVisible(true);
    }

    // Add Process
    private void addProcess() {

        if (simulationStarted) {

            JOptionPane.showMessageDialog(
                    this,
                    "Please reset the simulation before adding processes!"
            );

            return;
        }

        try {

            int arrivalTime = Integer.parseInt(
                    arrivalField.getText()
            );

            int burstTime = Integer.parseInt(
                    burstField.getText()
            );

            if (arrivalTime < 0 || burstTime <= 0) {

                JOptionPane.showMessageDialog(
                        this,
                        "Arrival Time must be >= 0 and Burst Time must be > 0"
                );

                return;
            }

            tableModel.addRow(new Object[]{
                    "P" + processCounter,
                    arrivalTime,
                    burstTime
            });

            processCounter++;

            arrivalField.setText("");
            burstField.setText("");

        } catch (NumberFormatException ex) {

            JOptionPane.showMessageDialog(
                    this,
                    "Please enter valid numbers!"
            );
        }
    }

    // Start Simulation
    private void startSimulation() {

        try {

            if (tableModel.getRowCount() == 0) {

                JOptionPane.showMessageDialog(
                        this,
                        "Please add at least one process!"
                );

                return;
            }

            int quantum = Integer.parseInt(
                    quantumField.getText()
            );

            if (quantum <= 0) {

                JOptionPane.showMessageDialog(
                        this,
                        "Time Quantum must be greater than zero!"
                );

                return;
            }

            int numberOfProcesses = tableModel.getRowCount();

            CPUProcess[] processes =
                    new CPUProcess[numberOfProcesses];

            for (int i = 0; i < numberOfProcesses; i++) {

                int processId = Integer.parseInt(
                        tableModel.getValueAt(i, 0)
                                .toString().substring(1)
                );

                int arrivalTime = Integer.parseInt(
                        tableModel.getValueAt(i, 1).toString()
                );

                int burstTime = Integer.parseInt(
                        tableModel.getValueAt(i, 2).toString()
                );

                processes[i] = new CPUProcess(
                        processId,
                        arrivalTime,
                        burstTime
                );
            }

            scheduler = new Scheduler(processes, quantum);

            simulationStarted = true;
            simulationFinished = false;

            startButton.setEnabled(false);
            nextButton.setEnabled(true);
            resetButton.setEnabled(true);

            arrivalField.setEnabled(false);
            burstField.setEnabled(false);
            quantumField.setEnabled(false);

            ganttPanel.setScheduler(scheduler);

            resultsModel.setRowCount(0);

            updateResults();

            statusLabel.setText(
                    "Simulation started. Press Next Step to execute."
            );

        } catch (NumberFormatException ex) {

            JOptionPane.showMessageDialog(
                    this,
                    "Please enter a valid Time Quantum!"
            );
        }
    }

    // Execute Next Step
    private void nextStep() {

        if (scheduler == null || simulationFinished) {
            return;
        }

        // Execute one step
        scheduler.executeNextStep();

        // Update Gantt Chart
        ganttPanel.setScheduler(scheduler);

        // Update Results Table
        updateResults();

        // Check if all processes completed
        boolean allCompleted = true;

        for (int i = 0; i < scheduler.getProcessCount(); i++) {

            if (scheduler.getProcess(i).getCompletionTime() == -1) {

                allCompleted = false;
                break;
            }
        }

        if (allCompleted) {

            simulationFinished = true;

            nextButton.setEnabled(false);

            statusLabel.setText(
                    "Simulation Completed!"
            );

            updateAverageStatistics();

            JOptionPane.showMessageDialog(
                    this,
                    "All processes have completed!"
            );

        } else {

            statusLabel.setText(
                    "Current CPU Time: " + scheduler.getCurrentTime()
                    + " | Press Next Step to continue."
            );
        }
    }

    // Update Results Table
    private void updateResults() {

        resultsModel.setRowCount(0);

        if (scheduler == null) {
            return;
        }

        for (int i = 0; i < scheduler.getProcessCount(); i++) {

            CPUProcess p = scheduler.getProcess(i);

            String completion = "-";
            String turnaround = "-";
            String waiting = "-";
            String response = "-";

            if (p.getCompletionTime() != -1) {

                int turnaroundTime =
                        p.getCompletionTime() - p.getArrivalTime();

                int waitingTime =
                        turnaroundTime - p.getBurstTime();

                int responseTime =
                        p.getFirstStartTime() - p.getArrivalTime();

                completion = String.valueOf(p.getCompletionTime());
                turnaround = String.valueOf(turnaroundTime);
                waiting = String.valueOf(waitingTime);
                response = String.valueOf(responseTime);

            } else if (p.getFirstStartTime() != -1) {

                response = String.valueOf(
                        p.getFirstStartTime() - p.getArrivalTime()
                );
            }

            resultsModel.addRow(new Object[]{

                    "P" + p.getProcessId(),
                    p.getStatus(),
                    p.getRemainingTime(),
                    completion,
                    turnaround,
                    waiting,
                    response
            });
        }

        if (!simulationFinished) {

            averageLabel.setText(
                    "Final average statistics will appear when all processes finish."
            );
        }
    }

    // Calculate Final Average Statistics
    private void updateAverageStatistics() {

        double totalWaiting = 0;
        double totalTurnaround = 0;
        double totalResponse = 0;

        int count = scheduler.getProcessCount();

        if (count == 0) {
            return;
        }

        for (int i = 0; i < count; i++) {

            CPUProcess p = scheduler.getProcess(i);

            int turnaround =
                    p.getCompletionTime() - p.getArrivalTime();

            int waiting =
                    turnaround - p.getBurstTime();

            int response =
                    p.getFirstStartTime() - p.getArrivalTime();

            totalWaiting += waiting;
            totalTurnaround += turnaround;
            totalResponse += response;
        }

        averageLabel.setText(String.format(

                "Average Waiting Time: %.2f    |    "
                + "Average Turnaround Time: %.2f    |    "
                + "Average Response Time: %.2f",

                totalWaiting / count,
                totalTurnaround / count,
                totalResponse / count
        ));
    }

    // Reset Simulation
    private void resetSimulation() {

        scheduler = null;

        simulationStarted = false;
        simulationFinished = false;

        startButton.setEnabled(true);
        nextButton.setEnabled(false);
        resetButton.setEnabled(false);

        arrivalField.setEnabled(true);
        burstField.setEnabled(true);
        quantumField.setEnabled(true);

        ganttPanel.setScheduler(null);

        resultsModel.setRowCount(0);

        averageLabel.setText(
                "Average Statistics will appear after simulation."
        );

        statusLabel.setText(
                "Simulation reset. Press Start Simulation to begin again."
        );
    }

    // Remove Selected Process
    private void removeProcess() {

        if (simulationStarted) {

            JOptionPane.showMessageDialog(
                    this,
                    "Please reset the simulation first!"
            );

            return;
        }

        int selectedRow = processTable.getSelectedRow();

        if (selectedRow == -1) {

            JOptionPane.showMessageDialog(
                    this,
                    "Please select a process first!"
            );

            return;
        }

        tableModel.removeRow(selectedRow);
    }

    // Clear All
    private void clearAll() {

        resetSimulation();

        tableModel.setRowCount(0);

        processCounter = 1;

        arrivalField.setText("");
        burstField.setText("");
        quantumField.setText("");

        statusLabel.setText(
                "All data cleared."
        );
    }
}
