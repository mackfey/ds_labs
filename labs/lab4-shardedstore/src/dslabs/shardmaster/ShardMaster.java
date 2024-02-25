package dslabs.shardmaster;

import dslabs.framework.Address;
import dslabs.framework.Application;
import dslabs.framework.Command;
import dslabs.framework.Result;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.apache.commons.lang3.tuple.Pair;

@ToString
@EqualsAndHashCode
public final class ShardMaster implements Application {
  public static final int INITIAL_CONFIG_NUM = 0;

  private final int numShards;

  // Your code here...
  private List<ShardConfig> shardConfigs = new ArrayList<>();
  //group id -> shard numbers size
  private PriorityQueue<Pair<Integer, Integer>> groupQueue;
  public ShardMaster(int numShards) {
    this.numShards = numShards;
  }

  public interface ShardMasterCommand extends Command {}

  @Data
  public static final class Join implements ShardMasterCommand {
    private final int groupId;
    private final Set<Address> servers;
  }

  @Data
  public static final class Leave implements ShardMasterCommand {
    private final int groupId;
  }

  @Data
  public static final class Move implements ShardMasterCommand {
    private final int groupId;
    private final int shardNum;
  }

  @Data
  public static final class Query implements ShardMasterCommand {
    private final int configNum;

    @Override
    public boolean readOnly() {
      return true;
    }
  }

  public interface ShardMasterResult extends Result {}

  @Data
  public static final class Ok implements ShardMasterResult {}

  @Data
  public static final class Error implements ShardMasterResult {}

  @Data
  public static final class ShardConfig implements ShardMasterResult {
    private final int configNum;

    // groupId -> <group members, shard numbers>
    private final Map<Integer, Pair<Set<Address>, Set<Integer>>> groupInfo;
  }

  @Override
  public Result execute(Command command) {
    if (command instanceof Join) {
      Join join = (Join) command;

      // Your code here...
      if (configNum() < INITIAL_CONFIG_NUM) {
        Set<Integer> shardRange = fullShardRange(numShards);
        Map<Integer, Pair<Set<Address>, Set<Integer>>> groupInfo =
            Map.of(join.groupId(), Pair.of(join.servers(), shardRange));
        shardConfigs.add(new ShardConfig(configNum() + 1, groupInfo));
        return new Ok();
      }

      Map<Integer, Pair<Set<Address>, Set<Integer>>> groupInfo =
          new HashMap<>(getLatestGroupInfo());
      if (groupInfo.containsKey(join.groupId())) return new Error();

      int shardQuotient = numShards / (groupInfo.size() + 1);
      Set<Integer> newGroupShards = new HashSet<>();
      groupInfo.put(join.groupId(), Pair.of(join.servers(), newGroupShards));

      for (int groupIdSrc : groupInfo.keySet()) {
        if (groupInfo.get(groupIdSrc).getRight().size() <= shardQuotient) continue;

        for (int groupIdDst : groupInfo.keySet()) {
          if (groupIdSrc == groupIdDst) continue;

          Pair<Set<Address>, Set<Integer>> groupSrc = groupInfo.get(groupIdSrc);
          Pair<Set<Address>, Set<Integer>> groupDst = groupInfo.get(groupIdDst);

          while (groupSrc.getRight().size() > shardQuotient
              && groupDst.getRight().size() < shardQuotient) {
            groupDst.getRight().add(groupSrc.getRight().iterator().next());
            groupSrc.getRight().remove(groupSrc.getRight().iterator().next());
          }
        }
      }

      shardConfigs.add(new ShardConfig(configNum() + 1, groupInfo));

      return new Ok();
    }

    if (command instanceof Leave) {
      Leave leave = (Leave) command;

      // Your code here...
      ShardConfig latestConfig = getLatestConfig();
      Map<Integer, Pair<Set<Address>, Set<Integer>>> groupInfo =
          new HashMap<>(getLatestGroupInfo());

      if (!groupInfo.containsKey(leave.groupId())) return new Error();
      if (groupInfo.get(leave.groupId()).getLeft().size() == 1) return new Error();

      int shardQuotient = numShards / (groupInfo.size() - 1);
      Set<Integer> newGroupShards = new HashSet<>(groupInfo.get(leave.groupId()).getRight());
      groupInfo.remove(leave.groupId());

      for (int groupId : groupInfo.keySet()) {
        Pair<Set<Address>, Set<Integer>> group = groupInfo.get(groupId);

        while (group.getRight().size() < shardQuotient
            && !newGroupShards.isEmpty()) {
          group.getRight().add(newGroupShards.iterator().next());
          newGroupShards.remove(newGroupShards.iterator().next());
        }
      }

      shardConfigs.add(new ShardConfig(configNum() + 1, groupInfo));

      return new Ok();
    }

    if (command instanceof Move) {
      Move move = (Move) command;

      // Your code here...
      Map<Integer, Pair<Set<Address>, Set<Integer>>> groupInfo =
          new HashMap<>(getLatestGroupInfo());

      if (move.shardNum() < 1
          || move.shardNum() > numShards
          ||!groupInfo.containsKey(move.groupId())
          || groupInfo.get(move.groupId()).getRight().contains(move.shardNum())) {
        return new Error();
      }

      int sourceId = -1;
      for (int groupId : groupInfo.keySet()) {
        Pair<Set<Address>, Set<Integer>> group = groupInfo.get(groupId);

        if (group.getRight().contains(move.shardNum())) {
          group.getRight().remove(move.shardNum());
          sourceId = groupId;
        }
      }

      groupInfo.get(move.groupId()).getRight().add(move.shardNum());
      shardConfigs.add(new ShardConfig(configNum() + 1, groupInfo));

      return new Ok();
    }

    if (command instanceof Query) {
      Query query = (Query) command;

      // Your code here...
      if (configNum() < INITIAL_CONFIG_NUM) {
        return new Error();
      }

      if (query.configNum() == -1
          || query.configNum() >= configNum()) {
        return shardConfigs.get(configNum());
      }

      return shardConfigs.get(query.configNum());
    }

    throw new IllegalArgumentException();
  }

  private Set<Integer> fullShardRange(int numShards) {
    return IntStream.rangeClosed(1, numShards).boxed().collect(Collectors.toSet());
  }

  private int configNum() {
    return shardConfigs.size() - 1;
  }

  private ShardConfig getLatestConfig() {
    ShardConfig latestConfig = shardConfigs.get(configNum());
    Map<Integer, Pair<Set<Address>, Set<Integer>>> clone = new HashMap<>();

    for (int groupId : latestConfig.groupInfo().keySet()) {
      Pair<Set<Address>, Set<Integer>> group = latestConfig.groupInfo().get(groupId);
      Set<Address> servers = new HashSet<>(group.getLeft());
      Set<Integer> shards = new HashSet<>(group.getRight());

      clone.put(groupId, Pair.of(servers, shards));
    }

    return new ShardConfig(latestConfig.configNum(), clone);
  }

  private Map<Integer, Pair<Set<Address>, Set<Integer>>> getLatestGroupInfo() {
    return new HashMap<>(getLatestConfig().groupInfo());
  }
}
