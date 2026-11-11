// This Source Code Form is subject to the terms of the Mozilla Public
// License, v. 2.0. If a copy of the MPL was not distributed with this
// file, You can obtain one at https://mozilla.org/MPL/2.0/.

package ghostcost;

import arc.Core;
import arc.Events;
import arc.files.Fi;
import arc.math.Mathf;
import arc.math.geom.QuadTree;
import arc.scene.event.InputEvent;
import arc.scene.event.InputListener;
import arc.scene.event.Touchable;
import arc.input.KeyCode;
import arc.scene.ui.Image;
import arc.scene.ui.Label;
import arc.scene.ui.TextButton;
import arc.scene.ui.layout.Table;
import arc.struct.ObjectMap;
import arc.struct.ObjectSet;
import arc.struct.Seq;
import arc.util.Align;
import arc.util.Eachable;
import arc.util.Time;
import java.lang.reflect.Field;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.entities.units.BuildPlan;
import mindustry.game.EventType.BlockBuildBeginEvent;
import mindustry.game.EventType.BlockBuildEndEvent;
import mindustry.game.EventType.Trigger;
import mindustry.gen.Building;
import mindustry.mod.Mod;
import mindustry.type.Item;
import mindustry.type.ItemStack;
import mindustry.ui.Styles;
import mindustry.world.Tile;
import mindustry.world.blocks.ConstructBlock.ConstructBuild;

public class GhostCostMod extends Mod {
    private Table hud;
    private String lastSig = "";
    private int frames;
    private float lastLog;
    private boolean placed;
    private final ObjectSet<Long> pendingRemove = new ObjectSet<>();

    @Override
    public void init(){
        try{
            rotateLog();
            if(Vars.ui == null || Vars.ui.hudGroup == null){
                log("FATAL: Vars.ui/hudGroup null");
                return;
            }
            hud = new Table();
            hud.name = "ghost-cost-hud";
            hud.touchable = Touchable.enabled;
            hud.margin(8f);
            hud.addListener(new InputListener(){
                float sx, sy;

                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    sx = x;
                    sy = y;
                    return true;
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer){
                    float nx = Mathf.clamp(hud.x + x - sx, 0f, Core.graphics.getWidth() - hud.getWidth());
                    float ny = Mathf.clamp(hud.y + y - sy, 0f, Core.graphics.getHeight() - hud.getHeight());
                    hud.setPosition(nx, ny);
                    placed = true;
                }

                @Override
                public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                    Core.settings.putFloat("ghost-cost.x", hud.x);
                    Core.settings.putFloat("ghost-cost.y", hud.y);
                    try{
                        Core.settings.forceSave();
                    }catch(Throwable ignored){
                    }
                }
            });
            Vars.ui.hudGroup.addChild(hud);

            Events.run(Trigger.update, this::update);
            Events.on(BlockBuildBeginEvent.class, e -> {
                if(e.breaking && e.tile != null){
                    pendingRemove.add(key(e.tile.x, e.tile.y));
                }
            });
            Events.on(BlockBuildEndEvent.class, e -> reset("build-end"));
            log("init ok");
        }catch(Throwable t){
            log("init ERROR: " + t);
        }
    }

    private void reset(String why){
        try{
            lastSig = "";
            log("reset: " + why);
        }catch(Throwable ignore){}
    }

    private void update(){
        try{
            frames++;
            if(!Vars.state.isGame() || Vars.player == null || Vars.player.team() == null) return;
            if(frames % 10 != 0) return;

            ObjectMap<Item, Integer> costs = new ObjectMap<>();
            int[] count = {0};
            int[] planCount = {0};
            StringBuilder dbg = new StringBuilder();

            purgeStale();
            countPlans(costs, count, planCount, dbg);

            ObjectSet<ConstructBuild> seen = new ObjectSet<>();
            for(Tile t : Vars.world.tiles){
                Building b = t.build;
                if(b instanceof ConstructBuild c){
                    boolean isBuild = c.current != null && c.current != Blocks.air
                        && b.team() == Vars.player.team()
                        && (c.wasConstructing || c.current != c.previous || c.progress <= 0.001f);
                    if(isBuild && seen.add(c)){
                        count[0]++;
                        for(ItemStack s : c.current.requirements){
                            costs.put(s.item, costs.get(s.item, 0) + s.amount);
                        }
                    }
                }
            }

            Seq<Item> items = new Seq<>();
            for(Item i : costs.keys()) items.add(i);
            items.sort((a, b) -> {
                int cmp = Integer.compare(costs.get(b, 0), costs.get(a, 0));
                return cmp != 0 ? cmp : a.localizedName.compareTo(b.localizedName);
            });

            StringBuilder sig = new StringBuilder();
            for(Item i : items) sig.append(i.name).append(':').append(costs.get(i, 0)).append(';');
            sig.append('|').append(count[0]);

            if(!lastSig.equals(sig.toString())){
                lastSig = sig.toString();
                rebuild(costs, items, count[0]);
            }

            hud.visible = true;
            if(!placed){
                placed = true;
                if(Core.settings.has("ghost-cost.x")){
                    float sx = Mathf.clamp(Core.settings.getFloat("ghost-cost.x", 0f),
                        0f, Math.max(0f, Core.graphics.getWidth() - hud.getWidth()));
                    float sy = Mathf.clamp(Core.settings.getFloat("ghost-cost.y", 0f),
                        0f, Math.max(0f, Core.graphics.getHeight() - hud.getHeight()));
                    hud.setPosition(sx, sy);
                }else{
                    hud.setPosition(Core.graphics.getWidth() * 0.75f, Core.graphics.getHeight(), Align.top);
                }
            }

            if(Time.time - lastLog > 5f){
                lastLog = Time.time;
                log("matched=" + count[0] + " plans=" + planCount[0] + dbg + inventory());
            }
        }catch(Throwable t){
            log("update ERROR: " + t);
        }
    }

    private static Field findField(Class<?> cls, String name){
        Class<?> c = cls;
        while(c != null){
            try{
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            }catch(Throwable t){
                c = c.getSuperclass();
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private void countPlans(ObjectMap<Item, Integer> costs, int[] count, int[] planCount, StringBuilder dbg){
        try{
            ObjectSet<Long> seenPos = new ObjectSet<>();
            Object input = Vars.control.input;
            if(input != null){
                Field fAll = findField(input.getClass(), "allPlans");
                if(fAll != null && fAll.get(input) instanceof Eachable){
                    ((Eachable<BuildPlan>)fAll.get(input)).each(p -> addPlan(p, "A", seenPos, costs, count, planCount, dbg));
                }
                Field fTree = findField(input.getClass(), "playerPlanTree");
                if(fTree != null && fTree.get(input) instanceof QuadTree){
                    collectTree((QuadTree<BuildPlan>)fTree.get(input), "T", seenPos, costs, count, planCount, dbg);
                }
                Field fOut = findField(input.getClass(), "plansOut");
                if(fOut != null && fOut.get(input) instanceof Seq){
                    for(Object o : (Seq<?>)fOut.get(input)){
                        if(o instanceof BuildPlan) addPlan((BuildPlan)o, "O", seenPos, costs, count, planCount, dbg);
                    }
                }
                Field fLast = findField(input.getClass(), "lastPlans");
                if(fLast != null && fLast.get(input) instanceof arc.struct.Queue){
                    for(Object o : (arc.struct.Queue<?>)fLast.get(input)){
                        if(o instanceof BuildPlan) addPlan((BuildPlan)o, "L", seenPos, costs, count, planCount, dbg);
                    }
                }
                Field fSel = findField(input.getClass(), "selectPlans");
                if(fSel != null && fSel.get(input) instanceof Seq){
                    for(Object o : (Seq<?>)fSel.get(input)){
                        if(o instanceof BuildPlan) addPlan((BuildPlan)o, "S", seenPos, costs, count, planCount, dbg);
                    }
                }
                Field fLine = findField(input.getClass(), "linePlans");
                if(fLine != null && fLine.get(input) instanceof Seq){
                    for(Object o : (Seq<?>)fLine.get(input)){
                        if(o instanceof BuildPlan) addPlan((BuildPlan)o, "N", seenPos, costs, count, planCount, dbg);
                    }
                }
            }
            QuadTree<BuildPlan> preview = Vars.player.previewPlanTree;
            if(preview != null) collectTree(preview, "P", seenPos, costs, count, planCount, dbg);
        }catch(Throwable t){
            log("countPlans ERROR: " + t);
        }
    }

    private void addPlan(BuildPlan p, String tag, ObjectSet<Long> seenPos, ObjectMap<Item, Integer> costs, int[] count, int[] planCount, StringBuilder dbg){
        try{
            if(p == null || p.block == null) return;
            long key = ((long)p.x << 32) | (p.y & 0xffffffffL);
            if(seenPos.contains(key)) return;
            seenPos.add(key);
            if(p.breaking){
                if(planCount[0] <= 10) dbg.append(" " + tag + "@" + p.x + "," + p.y + " " + p.block.name + "[brk] /");
                return;
            }
            if(p.block == Blocks.air) return;
            Tile t = Vars.world.tile(p.x, p.y);
            if(t == null) return;
            if(t.build != null){
                if(t.build instanceof ConstructBuild) return;
                if(t.build.block == p.block) return;
            }
            planCount[0]++;
            count[0]++;
            for(ItemStack s : p.block.requirements) costs.put(s.item, costs.get(s.item, 0) + s.amount);
            if(planCount[0] <= 10) dbg.append(" " + tag + "@" + p.x + "," + p.y + " " + p.block.name + " /");
        }catch(Throwable t2){
            log("addPlan ERROR: " + t2);
        }
    }

    @SuppressWarnings("unchecked")
    private void collectTree(QuadTree<BuildPlan> tree, String tag, ObjectSet<Long> seenPos, ObjectMap<Item, Integer> costs, int[] count, int[] planCount, StringBuilder dbg){
        try{
            if(tree.objects != null){
                for(Object o : tree.objects){
                    if(o instanceof BuildPlan) addPlan((BuildPlan)o, tag, seenPos, costs, count, planCount, dbg);
                }
            }
            if(tree.botLeft != null) collectTree(tree.botLeft, tag, seenPos, costs, count, planCount, dbg);
            if(tree.botRight != null) collectTree(tree.botRight, tag, seenPos, costs, count, planCount, dbg);
            if(tree.topLeft != null) collectTree(tree.topLeft, tag, seenPos, costs, count, planCount, dbg);
            if(tree.topRight != null) collectTree(tree.topRight, tag, seenPos, costs, count, planCount, dbg);
        }catch(Throwable t){
            log("tree ERROR: " + t);
        }
    }

    private static long key(int x, int y){
        return ((long)x << 32) | (y & 0xffffffffL);
    }

    private void purgeStale(){
        try{
            if(pendingRemove.isEmpty()) return;
            StringBuilder s = new StringBuilder("purge:");
            for(long k : pendingRemove){
                int x = (int)(k >> 32), y = (int)k;
                int removed = removePlansAt(x, y, s);
                s.append(" @" + x + "," + y + " removed=" + removed);
            }
            pendingRemove.clear();
            lastSig = "";
            log(s.toString());
        }catch(Throwable t){
            log("purge ERROR: " + t);
        }
    }

    @SuppressWarnings("unchecked")
    private int removePlansAt(int x, int y, StringBuilder s){
        try{
            int removed = 0;
            Object input = Vars.control.input;
            if(input == null) return 0;
            Field fTree = findField(input.getClass(), "playerPlanTree");
            if(fTree != null && fTree.get(input) instanceof QuadTree){
                QuadTree<BuildPlan> tree = (QuadTree<BuildPlan>)fTree.get(input);
                Seq<BuildPlan> hit = new Seq<>();
                collectMatching(tree, hit, x, y);
                for(BuildPlan p : hit){
                    if(tree.remove(p)) removed++;
                }
            }
            for(String nm : new String[]{"plansOut", "selectPlans", "linePlans"}){
                Field f = findField(input.getClass(), nm);
                if(f != null && f.get(input) instanceof Seq){
                    Seq<?> seq = (Seq<?>)f.get(input);
                    seq.removeAll(o -> o instanceof BuildPlan && ((BuildPlan)o).x == x && ((BuildPlan)o).y == y);
                }
            }
            Field fLast = findField(input.getClass(), "lastPlans");
            if(fLast != null && fLast.get(input) instanceof arc.struct.Queue){
                @SuppressWarnings("rawtypes")
                arc.struct.Queue q = (arc.struct.Queue)fLast.get(input);
                Seq<Object> keep = new Seq<>();
                for(int i = 0; i < q.size; i++){
                    Object o = q.get(i);
                    if(!(o instanceof BuildPlan) || ((BuildPlan)o).x != x || ((BuildPlan)o).y != y) keep.add(o);
                }
                q.clear();
                for(Object o : keep) q.add(o);
            }
            return removed;
        }catch(Throwable t){
            log("removePlansAt ERROR: " + t);
            return 0;
        }
    }

    @SuppressWarnings("unchecked")
    private void collectMatching(QuadTree<BuildPlan> tree, Seq<BuildPlan> out, int x, int y){
        if(tree.objects != null){
            for(Object o : tree.objects){
                if(o instanceof BuildPlan p && p.x == x && p.y == y) out.add(p);
            }
        }
        if(tree.botLeft != null) collectMatching(tree.botLeft, out, x, y);
        if(tree.botRight != null) collectMatching(tree.botRight, out, x, y);
        if(tree.topLeft != null) collectMatching(tree.topLeft, out, x, y);
        if(tree.topRight != null) collectMatching(tree.topRight, out, x, y);
    }

    private String inventory(){
        try{
            StringBuilder s = new StringBuilder(" | ");
            Object input = Vars.control.input;
            if(input != null){
                dumpField(input, "resultplan", s);
                dumpField(input, "bplan", s);
                dumpSize(input, "linePlans", s);
                dumpSize(input, "selectPlans", s);
                dumpSize(input, "lastPlans", s);
                dumpSize(input, "plansOut", s);
                dumpTreeSize(input, "playerPlanTree", s);
            }
            if(Vars.player != null){
                dumpTreeSize(Vars.player, "previewPlanTree", s);
                dumpSize(Vars.player, "previewPlansCurrent", s);
                dumpSize(Vars.player, "previewPlansAssembling", s);
            }
            return s.toString();
        }catch(Throwable t){
            return " inv ERROR " + t;
        }
    }

    private void dumpField(Object owner, String name, StringBuilder s){
        try{
            Field f = findField(owner.getClass(), name);
            Object v = f.get(owner);
            if(v instanceof BuildPlan){
                BuildPlan p = (BuildPlan)v;
                s.append(name + "=" + (p.block == null ? "null" : p.block.name) + "@" + p.x + "," + p.y + " brk=" + p.breaking + " ; ");
            }else{
                s.append(name + "=" + v + " ; ");
            }
        }catch(Throwable t){
            s.append(name + "=ERR ; ");
        }
    }

    private void dumpSize(Object owner, String name, StringBuilder s){
        try{
            Field f = findField(owner.getClass(), name);
            Object v = f.get(owner);
            if(v instanceof Seq) s.append(name + "(Seq)=" + ((Seq<?>)v).size + " ; ");
            else if(v instanceof arc.struct.Queue) s.append(name + "(Q)=" + ((arc.struct.Queue<?>)v).size + " ; ");
            else s.append(name + "=" + v + " ; ");
        }catch(Throwable t){
            s.append(name + "=ERR ; ");
        }
    }

    private void dumpTreeSize(Object owner, String name, StringBuilder s){
        try{
            Field f = findField(owner.getClass(), name);
            Object v = f.get(owner);
            if(v instanceof QuadTree) s.append(name + "(tree)=" + ((QuadTree<?>)v).totalObjects + " ; ");
            else s.append(name + "=" + v + " ; ");
        }catch(Throwable t){
            s.append(name + "=ERR ; ");
        }
    }

    private void log(String msg){
        try{
            Fi f = new Fi(System.getProperty("user.home") + "/.local/share/Mindustry/ghost-cost-debug.log");
            f.writeString(msg + "\n", true);
        }catch(Throwable ignore){}
    }

    private void rotateLog(){
        try{
            Fi f = new Fi(System.getProperty("user.home") + "/.local/share/Mindustry/ghost-cost-debug.log");
            if(f.exists() && f.length() > 3_000_000L) f.delete();
        }catch(Throwable ignore){}
    }

    private void rebuild(ObjectMap<Item, Integer> costs, Seq<Item> items, int count){
        hud.clearChildren();
        hud.add(new Label("[accent]Ghost blocks: " + count + "[]"));
        hud.row();
        for(Item item : items){
            String col = String.format("#%02x%02x%02x",
                (int)(item.color.r * 255f), (int)(item.color.g * 255f), (int)(item.color.b * 255f));
            Table row = new Table();
            row.add(new Image(item.uiIcon)).size(26f);
            row.add(new Label("[" + col + "]" + item.localizedName + "[]  " + costs.get(item, 0))).padLeft(6f);
            hud.add(row).padBottom(2f).left();
            hud.row();
        }
        if(items.isEmpty()){
            hud.add(new Label("[gray]no ghosts[]")).left();
            hud.row();
        }
        TextButton btn = new TextButton("[accent]Reset[]", Styles.defaultt);
        btn.touchable = Touchable.enabled;
        btn.clicked(() -> reset("button"));
        hud.add(btn).padTop(6f).height(28f).width(110f);
        hud.pack();
    }
}