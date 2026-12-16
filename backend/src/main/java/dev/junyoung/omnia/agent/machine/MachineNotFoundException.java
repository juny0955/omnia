package dev.junyoung.omnia.agent.machine;
import java.util.UUID;
public class MachineNotFoundException extends RuntimeException {
 public MachineNotFoundException(UUID id) { super("unknown machine: " + id); }
}
