package dslabs.atmostonce;

import dslabs.framework.Address;
import dslabs.framework.Application;
import dslabs.framework.Command;
import dslabs.framework.Result;
import java.util.HashMap;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.ToString;
import org.apache.commons.lang3.tuple.Pair;

@EqualsAndHashCode
@ToString
@RequiredArgsConstructor
public final class AMOApplication<T extends Application>
        implements Application {
    @Getter @NonNull private final T application;

    // Your code here...
    HashMap<Address, Pair<Integer, AMOResult>> cache = new HashMap<>();

    @Override
    public AMOResult execute(Command command) {
        if (!(command instanceof AMOCommand)) {
            throw new IllegalArgumentException();
        }

        AMOCommand amoCommand = (AMOCommand) command;

        // Your code here...
        if (alreadyExecuted(amoCommand)) {
            return cache.get(amoCommand.address()).getRight();
        }

        AMOResult amoResult = new AMOResult(
                application.execute(amoCommand.command()),
                amoCommand.sequenceNum());
        Pair<Integer, AMOResult> p =
                Pair.of(amoCommand.sequenceNum(), amoResult);
        cache.put(amoCommand.address(), p);

        return amoResult;
    }

    public Result executeReadOnly(Command command) {
        if (!command.readOnly()) {
            throw new IllegalArgumentException();
        }

        if (command instanceof AMOCommand) {
            return execute(command);
        }

        return application.execute(command);
    }

    public boolean alreadyExecuted(AMOCommand amoCommand) {
        // Your code here...
        return cache.containsKey(amoCommand.address())
                && cache.get(amoCommand.address()).getLeft() >= amoCommand.sequenceNum();
    }
}
