public class HistoryStack {

    private String[] stack;
    private int top;
    private int capacity;

    public HistoryStack(int capacity) {

        this.capacity = capacity;
        stack = new String[capacity];

        top = -1;
    }

    // Push
    public void push(String event) {

        if (isFull()) {
            System.out.println("Stack is Full!");
            return;
        }

        top++;

        stack[top] = event;

        System.out.println("Event Added: " + event);
    }

    // Pop
    public String pop() {

        if (isEmpty()) {
            System.out.println("Stack is Empty!");
            return null;
        }

        String event = stack[top];

        stack[top] = null;

        top--;

        return event;
    }

    // Peek
    public String peek() {

        if (isEmpty()) {
            return null;
        }

        return stack[top];
    }

    // Check Empty
    public boolean isEmpty() {
        return top == -1;
    }

    // Check Full
    public boolean isFull() {
        return top == capacity - 1;
    }

    // Size
    public int size() {
        return top + 1;
    }

    // Display
    public void display() {

        if (isEmpty()) {
            System.out.println("History is Empty!");
            return;
        }

        System.out.println("Execution History (Newest First):");

        for (int i = top; i >= 0; i--) {

            System.out.println(stack[i]);
        }
    }
}