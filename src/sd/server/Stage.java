package sd.server;

import java.util.ArrayList;
import java.util.List;

public class Stage {
    private final String id;
    private final String type;
    private int count;
    private List<Stage> nextStages;
    private List<Stage> prevStages;
    private StageState state;

    public Stage (String id, String type) {
        this.id = id;
        this.type = type;
        this.count = 0;
        this.nextStages = new ArrayList<>();
        this.prevStages = new ArrayList<>();
        this.state = StageState.PENDENTE;
    }

    public void addStage(Stage s) {
        this.nextStages.add(s);
        s.prevStages.add(this);
        s.count++;
    }

    public boolean remStage() {
        if (--this.count == 0) return true;
        return false;
    }

    public String getId() {
        return this.id;
    }

    public String getType() {
        return this.type;
    }

    public List<Stage> getNextStages() {
        return new ArrayList<>(this.nextStages);
    }

    public List<Stage> getPrevStages() {
        return new ArrayList<>(this.prevStages);
    }

    public StageState getState() {
        return this.state;
    }

    public void setState (StageState state) {
        this.state = state;
    }
}
