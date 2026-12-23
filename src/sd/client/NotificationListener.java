package sd.client;

public interface NotificationListener {
    
    public void onTaskBlocked(int tag); 

    public void onTaskResumed(int tag); 
}
