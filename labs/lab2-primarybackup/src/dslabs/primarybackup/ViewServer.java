package dslabs.primarybackup;

import static dslabs.primarybackup.PingCheckTimer.PING_CHECK_MILLIS;

import dslabs.atmostonce.AMOApplication;
import dslabs.framework.Address;
import dslabs.framework.Command;
import dslabs.framework.Node;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.Queue;
import lombok.Data;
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
  private View previousView = null;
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
    trackSender(m, sender);
    setPrimaryAck(m, sender);

    if (STARTUP_VIEWNUM == view.viewNum()) {
      initiateViewChange(true);
    }
    else if (null == view.backup() && getPrimaryAck()) {
      initiateViewChange(false);
    }
    if (view.viewNum() - 1 == previousView.viewNum()
        && null != view.backup()
        && null != view.primary()) send(new GetStateTransfer(), view.primary());
  }

  private void handleGetView(GetView m, Address sender) {
    // Your code here...
    send(new ViewReply(view), sender);
    //set(new PingCheckTimer(), PING_CHECK_MILLIS);
  }

  /* -----------------------------------------------------------------------------------------------
   *  Timer Handlers
   * ---------------------------------------------------------------------------------------------*/
  private void onPingCheckTimer(PingCheckTimer t) {
    // Your code here...
    if (livingNodes.isEmpty()
        || pingOrder.isEmpty()
        || (!getPrimaryAck() && view.viewNum() > INITIAL_VIEWNUM)) {
      if (null != view.primary()) send(new ViewReply(view), view.primary());
      if (null != view.backup()) send(new ViewReply(view), view.backup());
      livingNodes.clear();
      pingOrder.clear();
      set(t, PING_CHECK_MILLIS);
      return;
    }

    if (!livingNodes.containsKey(view.primary())) {
      initiateViewChange(view.backup());
    }
    else if (!livingNodes.containsKey(view.backup())
        && view.viewNum() > INITIAL_VIEWNUM) {
      initiateViewChange(view.primary());
    }

    if (view.viewNum() - 1 == previousView.viewNum()
        && null != view.backup()
        && null != view.primary()) send(new GetStateTransfer(), view.primary());

    livingNodes.clear();
    pingOrder.clear();
    set(t, PING_CHECK_MILLIS);
  }

  /* -----------------------------------------------------------------------------------------------
   *  Utils
   * ---------------------------------------------------------------------------------------------*/
  // Your code here...
  private boolean getPrimaryAck() {
    return null != primaryAck && primaryAck.getRight() == view.viewNum();
  }

  private void setPrimaryAck(Ping m, Address sender) {
    if (sender.equals(view.primary())) {
      primaryAck = Pair.of(sender, m.viewNum());
    }
  }

  private void trackSender(Ping m, Address sender) {
    if (livingNodes.containsKey(sender) && livingNodes.get(sender).viewNum() < m.viewNum()) {
      livingNodes.replace(sender, m);
    }
    else {
      livingNodes.put(sender, m);
    }
    pingOrder.add(sender);
  }

  private void initiateViewChange(boolean replacePrimary) {
    Address address = null;
    for (Address a : pingOrder) {
      if (!a.equals(view.primary())) {
        address = a;
        Address newPrimary = replacePrimary ? address : view.primary();
        Address newBackup = replacePrimary ? view.backup() : address;
        int viewNum = (!replacePrimary && null == view.backup() && null == newBackup)
            ? view.viewNum()
            : view.viewNum() + 1;
        previousView = view;
        view = new View(viewNum, newPrimary, newBackup);
        break;
      }
    }
  }

  private void initiateViewChange(Address survivor) {
    Address address = null;
    for (Address a : pingOrder) {
      if (!a.equals(survivor)) {
        address = a;
        break;
      }
    }
    int viewNum = (null == view.backup() && null == address)
        ? view.viewNum()
        : view.viewNum() + 1;
    previousView = view;
    view = new View(viewNum, survivor, address);
  }
}
