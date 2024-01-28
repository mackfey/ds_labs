package dslabs.primarybackup;

import static dslabs.primarybackup.PingCheckTimer.PING_CHECK_MILLIS;

import dslabs.framework.Address;
import dslabs.framework.Node;
import java.util.HashMap;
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
  private HashMap<Address, Ping> livingNodes = new HashMap<>();
  private Queue<Address> pingOrder = new LinkedList<>();
  private Pair<Address, Integer> primaryAck = null;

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
    if (livingNodes.containsKey(sender) && livingNodes.get(sender).viewNum() < m.viewNum()) {
      livingNodes.replace(sender, m);
    }
    else {
      livingNodes.put(sender, m);
    }

    if (sender.equals(view.primary())) {
      primaryAck = Pair.of(sender, m.viewNum());
    }
    pingOrder.add(sender);
    send(new Ping(view.viewNum()), sender);
  }

  private void handleGetView(GetView m, Address sender) {
    // Your code here...
    if (null == view.primary() && null == view.backup()) {
      Address address = null;
      for (Address a : pingOrder) {
        if (!a.equals(view.primary())) {
          address = a;
          view = new View(view.viewNum() + 1, address, null);
          break;
        }
      }
    }
    else if (null == view.backup() && primaryAck()) {
      Address address = null;
      for (Address a : pingOrder) {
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
    if (livingNodes.isEmpty()
        || pingOrder.isEmpty()
        || !primaryAck()) {
      send(new ViewReply(view), view.primary());
      livingNodes.clear();
      pingOrder.clear();
      set(t, PING_CHECK_MILLIS);
      return;
    }

    if (!livingNodes.containsKey(view.primary())) {
      Address address = null;
      for (Address a : pingOrder) {
        if (!a.equals(view.backup())) {
          address = a;
          break;
        }
      }

      view = new View(view.viewNum() + 1, view.backup(), address);
      send(new ViewReply(view), address);
    }
    else if (!livingNodes.containsKey(view.backup())) {
      Address address =  null;
      for (Address a : pingOrder) {
        if (!a.equals(view.primary())) {
          address = a;
          break;
        }
      }

      view = new View(view.viewNum() + 1, view.primary(), address);
      send(new ViewReply(view), address);
    }

    livingNodes.clear();
    pingOrder.clear();
    set(t, PING_CHECK_MILLIS);
  }

  /* -----------------------------------------------------------------------------------------------
   *  Utils
   * ---------------------------------------------------------------------------------------------*/
  // Your code here...
  private boolean primaryAck() {
    return null != primaryAck && primaryAck.getRight() == view.viewNum();
  }
}
