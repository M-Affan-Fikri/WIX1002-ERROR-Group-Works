import java.util.Scanner;

public class Q5 {
    public static int findConsecutiveSeats(int[] row, int groupSize) {
        int availableCount = 0;

        for (int i = 0; i < row.length; i++) {
            if (row[i] == 0) {
                availableCount++;
            } else {
                availableCount = 0;
            }

            if (availableCount == groupSize) {
                return i - groupSize + 1;
            }
        }

        return -1;
    }

    public static boolean bookGroup(int[][] seats, int groupSize) {
        for (int row = 0; row < seats.length; row++) {
            int startingSeat = findConsecutiveSeats(seats[row], groupSize);

            if (startingSeat != -1) {
                for (int seat = startingSeat;
                        seat < startingSeat + groupSize; seat++) {
                    seats[row][seat] = 1;
                }

                System.out.println("Booked Row " + (row + 1)
                        + ", Seats " + (startingSeat + 1)
                        + "-" + (startingSeat + groupSize) + ".");
                return true;
            }
        }

        return false;
    }

    public static void displaySeats(int[][] seats) {
        for (int row = 0; row < seats.length; row++) {
            for (int seat = 0; seat < seats[row].length; seat++) {
                System.out.print(seats[row][seat]);

                if (seat < seats[row].length - 1) {
                    System.out.print(" ");
                }
            }
            System.out.println();
        }
    }

    public static void main(String[] args) {
        Scanner input = new Scanner(System.in);
        int numberOfRows;
        int seatsPerRow;

        do {
            System.out.print("Enter rows and seats per row: ");
            numberOfRows = input.nextInt();
            seatsPerRow = input.nextInt();

            if (numberOfRows < 1 || numberOfRows > 5
                    || seatsPerRow < 3 || seatsPerRow > 10) {
                System.out.println("Rows must be 1-5 and seats must be 3-10.");
            }
        } while (numberOfRows < 1 || numberOfRows > 5
                || seatsPerRow < 3 || seatsPerRow > 10);

        int[][] seats = new int[numberOfRows][seatsPerRow];

        for (int row = 0; row < numberOfRows; row++) {
            boolean validRow;

            do {
                validRow = true;
                System.out.print("Enter row " + (row + 1) + ": ");

                for (int seat = 0; seat < seatsPerRow; seat++) {
                    seats[row][seat] = input.nextInt();

                    if (seats[row][seat] != 0 && seats[row][seat] != 1) {
                        validRow = false;
                    }
                }

                if (!validRow) {
                    System.out.println("Seat values must be 0 or 1. Enter the row again.");
                }
            } while (!validRow);
        }

        int numberOfRequests;

        do {
            System.out.print("Enter number of booking requests: ");
            numberOfRequests = input.nextInt();

            if (numberOfRequests < 1 || numberOfRequests > 10) {
                System.out.println("Booking requests must be from 1 to 10.");
            }
        } while (numberOfRequests < 1 || numberOfRequests > 10);

        for (int request = 1; request <= numberOfRequests; request++) {
            int groupSize;

            do {
                System.out.print("Request " + request + " group size: ");
                groupSize = input.nextInt();

                if (groupSize < 1 || groupSize > seatsPerRow) {
                    System.out.println("Group size must be from 1 to "
                            + seatsPerRow + ".");
                }
            } while (groupSize < 1 || groupSize > seatsPerRow);

            System.out.println("Request " + request + ":");

            if (!bookGroup(seats, groupSize)) {
                System.out.println("Booking unsuccessful.");
            }

            displaySeats(seats);
            System.out.println();
        }

        input.close();
    }
}
