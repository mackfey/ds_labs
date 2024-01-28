package dslabs.primarybackup;

import static dslabs.primarybackup.PingCheckTimer.PING_CHECK_MILLIS;

import dslabs.framework.Address;
import dslabs.framework.Node;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.Queue;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.apache.commons.lang3.tuple.Pair;

@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
class ViewServer extends Node {
  static final int STARTUP_VIEWNUM = 0;
  private static final int INITIAL_VIEWNUM = 1;

  // Your code here...
  private View view = null;
  private HashSet<Address> livingNodes = new HashSet<>();
  private Queue<Pair<Ping, Address>> pingQueue = new LinkedList<>();

  /* -----------------------------------------------------------------------------------------------
   *  Construction and Initialization
   * ---------------------------------------------------------------------------------------------*/
  public ViewServer(Address address) {
    super(address);
  }

  @Override
  public void init() {
    set(new PingCheckTimer(), PING_CHECK_MILLIS);
    // Your code here...
    view = new View(STARTUP_VIEWNUM, null, null);
  }

  /* -----------------------------------------------------------------------------------------------
   *  Message Handlers
   * ---------------------------------------------------------------------------------------------*/
  private void handlePing(Ping m, Address sender) {
    // Your code here...
    if (STARTUP_VIEWNUM == view.viewNum()) {
      view = new View(INITIAL_VIEWNUM, sender, null);
      return;
    }
    else if (INITIAL_VIEWNUM == view.viewNum()) {
      if (view.primary().equals(sender)) return;
      view = new View(INITIAL_VIEWNUM + 1, view.primary(), sender);
      return;
    }

    Pair<Ping, Address> pair = Pair.of(m, sender);
    if (livingNodes.contains(sender)) return;

    livingNodes.add(sender);
    pingQueue.add(pair);

    send(new Ping(view.viewNum()), sender);
  }

  private void handleGetView(GetView m, Address sender) {
    // Your code here...
    if (null == view.backup() && view.viewNum() > INITIAL_VIEWNUM) {
      Address address = null;
      for (Address a : livingNodes) {
        if (!a.equals(view.primary())) {
          address = a;
          view = new View(view.viewNum() + 1, view.primary(), address);
          break;
        }
      }
    }
    send(new ViewReply(view), sender);
  }

  /* -----------------------------------------------------------------------------------------------
   *  Timer Handlers
   * ---------------------------------------------------------------------------------------------*/
  private void onPingCheckTimer(PingCheckTimer t) {
    // Your code here...
    if (pingQueue.isEmpty()) return;

    if (!livingNodes.contains(view.primary())) {
      Address address = null;
      while (!pingQueue.isEmpty()) {
        Pair<Ping, Address> pair = pingQueue.poll();
        if (livingNodes.contains(pair.getRight()) && !pair.getRight().equals(view.backup())) {
          address = pair.getRight();
          break;
        }
      }

      view = new View(view.viewNum() + 1, view.backup(), address);
      send(new ViewReply(view), address);
      return;
    }
    else if (!livingNodes.contains(view.backup())) {
      Address address =  null;
      while (!pingQueue.isEmpty()) {
        Pair<Ping, Address> pair = pingQueue.poll();
        if (livingNodes.contains(pair.getRight()) && !pair.getRight().equals(view.primary())) {
          address = pair.getRight();
          break;
        }
      }

      view = new View(view.viewNum() + 1, view.primary(), address);
      send(new ViewReply(view), address);
      return;
    }

    livingNodes.clear();
    pingQueue.clear();
    set(t, PING_CHECK_MILLIS);
  }

  /* -----------------------------------------------------------------------------------------------
   *  Utils
   * ---------------------------------------------------------------------------------------------*/
  // Your code here...
}
