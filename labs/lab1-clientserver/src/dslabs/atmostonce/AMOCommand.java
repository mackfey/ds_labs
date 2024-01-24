package dslabs.atmostonce;

import dslabs.framework.Address;
import dslabs.framework.Command;
import lombok.Data;

@Data
public final class AMOCommand implements Command {
    // Your code here...
    private final Address address;
    private final Command command;
    private final int sequenceNum;
}
