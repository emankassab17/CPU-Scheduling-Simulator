public class CircularQueue {

    private CPUProcess[] queue;

    private int front;
    private int rear;
    private int count;
    private int capacity;

    public CircularQueue(int capacity) {

        this.capacity = capacity;
        queue = new CPUProcess[capacity];

        front = 0;
        rear = -1;
        count = 0;
    }

    // Add Process
    public void enqueue(CPUProcess process) {

        if (isFull()) {
            System.out.println("Queue is Full!");
            return;
        }

        rear = (rear + 1) % capacity; //circularqueue

        queue[rear] = process;

        count++;

        System.out.println("Process P" + process.getProcessId()
                + " added to Queue.");
    }

    // Remove Process
    public CPUProcess dequeue() {

        if (isEmpty()) {
            System.out.println("Queue is Empty!");
            return null;
        }

        CPUProcess process = queue[front];

        queue[front] = null;

        front = (front + 1) % capacity;

        count--;

        return process;
    }

    // Get first Process
    public CPUProcess peek() {

        if (isEmpty()) {
            return null;
        }

        return queue[front];
    }

    // Check if Queue is Empty
    public boolean isEmpty() {
        return count == 0;
    }

    // Check if Queue is Full
    public boolean isFull() {
        return count == capacity;
    }

    // Get number of Processes
    public int size() {
        return count;
    }

    // Display Queue
    public void display() {

        if (isEmpty()) {
            System.out.println("Queue is Empty!");
            return;
        }

        System.out.print("Ready Queue: ");

        for (int i = 0; i < count; i++) {

            int index = (front + i) % capacity;

            System.out.print("P"
                    + queue[index].getProcessId()
                    + " ");
        }

        System.out.println();
    }
}