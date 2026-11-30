package net.rasanovum.createrailballast;

import net.rasanovum.createrailballast.client.BallastRenderer;
import net.rasanovum.rosetta.entrypoint.RosettaClientEntrypoint;
import net.rasanovum.rosetta.entrypoint.RosettaCommonEntrypoint;
import net.rasanovum.rosetta.entrypoint.RosettaEntrypoints;

//? if fabric {
/*import net.fabricmc.api.ModInitializer;
*///?} else if forge {
/*import net.minecraftforge.fml.common.Mod;
*///?} else {
import net.neoforged.fml.common.Mod;
//?}

//? if !fabric
@Mod(RailBallastEntrypoint.MOD_ID)
public final class RailBallastEntrypoint /*? if fabric {*/ /*implements ModInitializer*/ /*?}*/ {
    public static final String MOD_ID = "create_rail_ballast";

    //? if fabric {
    /*@Override
    public void onInitialize() {
        initialize();
    }
    *///?} else {
    public RailBallastEntrypoint() {
        initialize();
    }
    //?}

    private void initialize() {
        BallastStorage.initialize();
        TrackCollision.initialize();
        RosettaEntrypoints.register(new RosettaCommonEntrypoint() {
            @Override
            public RosettaClientEntrypoint clientEntrypoint() {
                return new BallastRenderer();
            }
        });
    }
}

