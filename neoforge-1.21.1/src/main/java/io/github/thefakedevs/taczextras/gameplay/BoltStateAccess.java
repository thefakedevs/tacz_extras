package io.github.thefakedevs.taczextras.gameplay;

/** Optional state attached to one server-side TaCZ ShooterDataHolder. */
public interface BoltStateAccess {
    BoltMemory taczExtras$getBolts();
    void taczExtras$setBolts(BoltMemory memory);
}
