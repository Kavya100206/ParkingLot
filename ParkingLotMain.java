import java.util.*;

/* ================= ENUMS ================= */

enum VehicleType { BIKE, CAR, BUS }
enum SlotType { SMALL, MEDIUM, LARGE }

/* ================= VEHICLE ================= */

abstract class Vehicle {
    String number;
    VehicleType type;
    Vehicle(String number, VehicleType type) {
        this.number = number;
        this.type = type;
    }
}

class Bike extends Vehicle { Bike(String n) { super(n, VehicleType.BIKE); } }
class Car  extends Vehicle { Car(String n)  { super(n, VehicleType.CAR);  } }
class Bus  extends Vehicle { Bus(String n)  { super(n, VehicleType.BUS);  } }

/* ================= VEHICLE FACTORY ================= */

class VehicleFactory {
    static Vehicle createVehicle(VehicleType type, String number) {
        switch (type) {
            case BIKE: return new Bike(number);
            case CAR:  return new Car(number);
            case BUS:  return new Bus(number);
        }
        throw new IllegalArgumentException("Unknown vehicle type: " + type);
    }
}

/* ================= ENTRY GATE ================= */

class EntryGate {
    int id;
    int x, y; // gate coordinates for distance calculation

    EntryGate(int id, int x, int y) {
        this.id = id;
        this.x  = x;
        this.y  = y;
    }
}

/* ================= SLOT ================= */

class ParkingSlot {
    int id;
    SlotType type;
    int x, y; // slot coordinates
    boolean occupied = false;
    Vehicle vehicle;

    ParkingSlot(int id, SlotType type, int x, int y) {
        this.id   = id;
        this.type = type;
        this.x    = x;
        this.y    = y;
    }

    // Manhattan distance from a gate
    int distanceTo(EntryGate gate) {
        return Math.abs(this.x - gate.x) + Math.abs(this.y - gate.y);
    }

    boolean canFit(Vehicle v) {
        switch (v.type) {
            case BIKE: return true;                                         // bike fits anywhere
            case CAR:  return type == SlotType.MEDIUM || type == SlotType.LARGE;
            case BUS:  return type == SlotType.LARGE;
        }
        return false;
    }
}

/* ================= LEVEL ================= */

class Level {
    int levelNumber;
    List<ParkingSlot> slots = new ArrayList<>();

    Level(int levelNumber, int small, int medium, int large, int startId) {
        this.levelNumber = levelNumber;
        int id  = startId;
        int col = 0;

        for (int i = 0; i < small;  i++) slots.add(new ParkingSlot(id++, SlotType.SMALL,  col++ * 10, levelNumber * 20));
        for (int i = 0; i < medium; i++) slots.add(new ParkingSlot(id++, SlotType.MEDIUM, col++ * 10, levelNumber * 20));
        for (int i = 0; i < large;  i++) slots.add(new ParkingSlot(id++, SlotType.LARGE,  col++ * 10, levelNumber * 20));
    }
}

/* ================= PARKING STRATEGY ================= */

interface ParkingStrategy {
    /**
     * Find the best available slot for the vehicle.
     * @param levels        all levels in the lot
     * @param v             vehicle to park
     * @param requested     preferred slot type (null = any compatible type)
     * @param gate          entry gate used — distance is measured from here
     */
    ParkingSlot findSlot(List<Level> levels, Vehicle v, SlotType requested, EntryGate gate);
}

class NearestParkingStrategy implements ParkingStrategy {

    @Override
    public ParkingSlot findSlot(List<Level> levels, Vehicle v, SlotType requested, EntryGate gate) {
        ParkingSlot best = null;
        int bestDist = Integer.MAX_VALUE;

        for (Level l : levels) {
            for (ParkingSlot s : l.slots) {
                if (s.occupied || !s.canFit(v)) continue;
                if (requested != null && s.type != requested) continue;

                int dist = s.distanceTo(gate);
                if (dist < bestDist) {
                    bestDist = dist;
                    best     = s;
                }
            }
        }
        return best;
    }
}

/* ================= BILLING STRATEGY ================= */

interface BillingStrategy {
    double calc(long durationHours);
}

class SmallBilling  implements BillingStrategy { public double calc(long h) { return h * 10; } }
class MediumBilling implements BillingStrategy { public double calc(long h) { return h * 20; } }
class LargeBilling  implements BillingStrategy { public double calc(long h) { return h * 30; } }

/* ================= TICKET ================= */

class ParkingTicket {
    private static int idGen = 1;

    int      id;
    Vehicle  vehicle;
    int      slotId;
    SlotType slotType;   // explicitly stored as required by the spec
    long     entryTime;  // epoch milliseconds

    // Keep a package-private reference so exit() can free the slot
    ParkingSlot slot;

    ParkingTicket(Vehicle vehicle, ParkingSlot slot, long entryTime) {
        this.id        = idGen++;
        this.vehicle   = vehicle;
        this.slot      = slot;
        this.slotId    = slot.id;
        this.slotType  = slot.type;   // copied at issue time — survives slot state changes
        this.entryTime = entryTime;
    }

    @Override
    public String toString() {
        return String.format(
            "Ticket #%d | Vehicle: %s | Slot: %d (%s) | Entry: %d ms",
            id, vehicle.number, slotId, slotType, entryTime
        );
    }
}

/* ================= BILL ================= */

class Bill {
    int    ticketId;
    long   durationHours;
    double amount;

    Bill(int ticketId, long durationHours, double amount) {
        this.ticketId      = ticketId;
        this.durationHours = durationHours;
        this.amount        = amount;
    }

    @Override
    public String toString() {
        return String.format(
            "Bill for Ticket #%d | Duration: %d hr(s) | Amount: Rs %.2f",
            ticketId, durationHours, amount
        );
    }
}

/* ================= PARKING LOT (Singleton) ================= */

class ParkingLot {

    // Thread-safe lazy singleton
    private static volatile ParkingLot instance;

    private final List<Level>                    levels  = new ArrayList<>();
    private final Map<Integer, EntryGate>        gates   = new HashMap<>();
    private final Map<Integer, ParkingTicket>    tickets = new HashMap<>();
    private final Map<SlotType, BillingStrategy> billing = new EnumMap<>(SlotType.class);
    private       ParkingStrategy                strategy = new NearestParkingStrategy();

    private ParkingLot() {
        billing.put(SlotType.SMALL,  new SmallBilling());
        billing.put(SlotType.MEDIUM, new MediumBilling());
        billing.put(SlotType.LARGE,  new LargeBilling());
    }

    static ParkingLot getInstance() {
        if (instance == null) {
            synchronized (ParkingLot.class) {
                if (instance == null) instance = new ParkingLot();
            }
        }
        return instance;
    }

    void addLevel(Level l)      { levels.add(l); }
    void addGate(EntryGate g)   { gates.put(g.id, g); }
    void setStrategy(ParkingStrategy s) { this.strategy = s; }

    /**
     * Park a vehicle.
     *
     * @param vehicle       vehicle to park
     * @param entryTimeMs   entry timestamp in milliseconds
     * @param requested     preferred slot type (null = any compatible)
     * @param entryGateId   ID of the gate the vehicle entered through
     * @return              parking ticket, or null if no slot available
     */
    ParkingTicket park(Vehicle vehicle, long entryTimeMs, SlotType requested, int entryGateId) {

        EntryGate gate = gates.get(entryGateId);
        if (gate == null) {
            System.out.println("Unknown gate ID: " + entryGateId);
            return null;
        }

        ParkingSlot slot = strategy.findSlot(levels, vehicle, requested, gate);

        if (slot == null) {
            System.out.println("No available slot for " + vehicle.number);
            return null;
        }

        slot.occupied = true;
        slot.vehicle  = vehicle;

        ParkingTicket ticket = new ParkingTicket(vehicle, slot, entryTimeMs);
        tickets.put(ticket.id, ticket);

        System.out.println("Parked " + vehicle.number
            + " → Slot " + slot.id + " [" + slot.type + "]"
            + " | Gate " + entryGateId
            + " | Distance: " + slot.distanceTo(gate));
        System.out.println(ticket);

        return ticket;
    }

    /**
     * Process vehicle exit.
     *
     * @param ticketId    ID from the parking ticket
     * @param exitTimeMs  exit timestamp in milliseconds
     * @return            Bill object, or null if ticket not found
     */
    Bill exit(int ticketId, long exitTimeMs) {

        ParkingTicket ticket = tickets.get(ticketId);
        if (ticket == null) {
            System.out.println("Ticket #" + ticketId + " not found.");
            return null;
        }

        // Convert milliseconds → hours, minimum 1 hour charge
        long durationMs    = exitTimeMs - ticket.entryTime;
        long durationHours = Math.max(1, durationMs / (1000L * 60 * 60));

        BillingStrategy bs = billing.get(ticket.slotType);
        double amount      = bs.calc(durationHours);

        // Free the slot
        ticket.slot.occupied = false;
        ticket.slot.vehicle  = null;
        tickets.remove(ticketId);

        Bill bill = new Bill(ticketId, durationHours, amount);
        System.out.println(bill);
        return bill;
    }

    /** Print current availability by slot type. */
    void status() {
        int small = 0, medium = 0, large = 0;
        for (Level level : levels) {
            for (ParkingSlot s : level.slots) {
                if (!s.occupied) {
                    switch (s.type) {
                        case SMALL:  small++;  break;
                        case MEDIUM: medium++; break;
                        case LARGE:  large++;  break;
                    }
                }
            }
        }
        System.out.println("Available → SMALL: " + small
            + " | MEDIUM: " + medium
            + " | LARGE: " + large);
    }
}

/* ================= MAIN ================= */

public class ParkingLotMain {

    public static void main(String[] args) {

        ParkingLot lot = ParkingLot.getInstance();

        // Add two levels
        lot.addLevel(new Level(1, 3, 3, 2, 1));
        lot.addLevel(new Level(2, 3, 3, 2, 100));

        // Add entry gates (id, x, y)
        lot.addGate(new EntryGate(1, 0, 0));   // near level-1 left end
        lot.addGate(new EntryGate(2, 80, 40));  // near level-2 right end

        // Create vehicles
        Vehicle bike = VehicleFactory.createVehicle(VehicleType.BIKE, "KA01");
        Vehicle car  = VehicleFactory.createVehicle(VehicleType.CAR,  "KA02");
        Vehicle bus  = VehicleFactory.createVehicle(VehicleType.BUS,  "KA03");

        System.out.println("\n--- PARKING ---");

        // Use epoch milliseconds for time (1 hour = 3_600_000 ms)
        long t0 = 0L;
        ParkingTicket t1 = lot.park(bike, t0,                 null,           1); // any slot, gate 1
        ParkingTicket t2 = lot.park(car,  t0,                 SlotType.MEDIUM, 1); // prefer medium, gate 1
        ParkingTicket t3 = lot.park(bus,  t0,                 null,           2); // any slot, gate 2

        System.out.println("\n--- STATUS AFTER PARKING ---");
        lot.status();

        System.out.println("\n--- EXIT ---");
        lot.exit(t1.id, t0 + 4 * 3_600_000L);  // 4 hours later
        lot.exit(t2.id, t0 + 6 * 3_600_000L);  // 6 hours later

        System.out.println("\n--- STATUS AFTER EXITS ---");
        lot.status();
    }
}