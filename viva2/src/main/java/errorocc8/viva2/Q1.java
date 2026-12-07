import java.util.Scanner;

public class Q1 {
    static int[] smallLocker = {10, 20, 30};
    static int[] mediumLocker = {20, 30, 40};
    static int[] largeLocker = {30, 40, 50};

    public static void sortDimensions(int[] dimensions) {
        int temp;

        if (dimensions[0] > dimensions[1]) {
            temp = dimensions[0];
            dimensions[0] = dimensions[1];
            dimensions[1] = temp;
        }

        if (dimensions[1] > dimensions[2]) {
            temp = dimensions[1];
            dimensions[1] = dimensions[2];
            dimensions[2] = temp;
        }

        if (dimensions[0] > dimensions[1]) {
            temp = dimensions[0];
            dimensions[0] = dimensions[1];
            dimensions[1] = temp;
        }
    }

    public static boolean canFit(int[] parcel, int[] locker) {
        return parcel[0] <= locker[0]
                && parcel[1] <= locker[1]
                && parcel[2] <= locker[2];
    }

    public static int assignLocker(int[] parcel, int[] available) {
        if (canFit(parcel, smallLocker) && available[0] > 0) {
            available[0]--;
            return 0;
        }

        if (canFit(parcel, mediumLocker) && available[1] > 0) {
            available[1]--;
            return 1;
        }

        if (canFit(parcel, largeLocker) && available[2] > 0) {
            available[2]--;
            return 2;
        }

        return -1;
    }

    public static void main(String[] args) {
        Scanner input = new Scanner(System.in);
        int[] available = new int[3];
        int numberOfParcels;

        do {
            System.out.print("Enter available lockers (Small Medium Large): ");
            available[0] = input.nextInt();
            available[1] = input.nextInt();
            available[2] = input.nextInt();

            if (available[0] < 0 || available[0] > 20
                    || available[1] < 0 || available[1] > 20
                    || available[2] < 0 || available[2] > 20) {
                System.out.println("Each quantity must be from 0 to 20.");
            }
        } while (available[0] < 0 || available[0] > 20
                || available[1] < 0 || available[1] > 20
                || available[2] < 0 || available[2] > 20);

        do {
            System.out.print("Enter number of parcels: ");
            numberOfParcels = input.nextInt();

            if (numberOfParcels < 1 || numberOfParcels > 20) {
                System.out.println("Number of parcels must be from 1 to 20.");
            }
        } while (numberOfParcels < 1 || numberOfParcels > 20);

        for (int i = 1; i <= numberOfParcels; i++) {
            int[] parcel = new int[3];

            do {
                System.out.print("Parcel " + i + " dimensions: ");
                parcel[0] = input.nextInt();
                parcel[1] = input.nextInt();
                parcel[2] = input.nextInt();

                if (parcel[0] < 1 || parcel[0] > 100
                        || parcel[1] < 1 || parcel[1] > 100
                        || parcel[2] < 1 || parcel[2] > 100) {
                    System.out.println("Each dimension must be from 1 to 100.");
                }
            } while (parcel[0] < 1 || parcel[0] > 100
                    || parcel[1] < 1 || parcel[1] > 100
                    || parcel[2] < 1 || parcel[2] > 100);

            sortDimensions(parcel);
            int result = assignLocker(parcel, available);

            if (result == 0) {
                System.out.println("Parcel " + i + ": Small locker assigned.");
            } else if (result == 1) {
                System.out.println("Parcel " + i + ": Medium locker assigned.");
            } else if (result == 2) {
                System.out.println("Parcel " + i + ": Large locker assigned.");
            } else if (!canFit(parcel, largeLocker)) {
                System.out.println("Parcel " + i
                        + ": Parcel exceeds all locker sizes.");
            } else {
                System.out.println("Parcel " + i
                        + ": No suitable locker available.");
            }
        }

        System.out.println("\nRemaining lockers:");
        System.out.println("Small: " + available[0]);
        System.out.println("Medium: " + available[1]);
        System.out.println("Large: " + available[2]);

        input.close();
    }
}
