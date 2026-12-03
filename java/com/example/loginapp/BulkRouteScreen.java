package com.example.loginapp;

import android.content.*;
import android.net.Uri;
import android.widget.*;
import android.view.View;
import android.graphics.Color;
import android.location.Location;
import android.Manifest;
import android.content.pm.PackageManager;
import androidx.core.app.ActivityCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import com.example.loginapp.net.*;
import com.example.loginapp.net.model.*;
import com.google.android.gms.location.*;
import retrofit2.*;
import java.util.*;

/** Isolated bulk UI; legacy single delivery activity is retained. */
final class BulkRouteScreen {
    private final BulkTaskActivity activity;
    private final long tx;
    private final Runnable completed;
    private final ApiService api = ApiClient.get().create(ApiService.class);
    private final LinearLayout root, header, footer;
    private TaskDetailsResponse.Data latest;
    private boolean busy, closed, sheetOpen;
    private long lastShownId;
    private View sheetOverlay;
    private long selectedId;
    private TaskDetailsResponse.Task active;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable tick = new Runnable() { public void run() {
        if (closed) return;
        // TEMP: if (!busy && active != null && "started".equalsIgnoreCase(active.task_status)) checkArrival(active);
        handler.postDelayed(this, 4000);
    }};
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (closed || i.getLongExtra(Actions.EXTRA_TX_ID, 0) != tx) return;
            if (Actions.TASK_REVOKED.equals(i.getAction())) {
                close(); activity.finish(); return;
            }
            if (Actions.TASK_STATUS_CHANGED.equals(i.getAction())) {
                long rowId = i.getLongExtra(Actions.EXTRA_TASK_TX_ID, 0L);
                String status = i.getStringExtra(Actions.EXTRA_TASK_STATUS);
                String msg = i.getStringExtra(Actions.EXTRA_STATUS_MESSAGE);
                String taskName = "Task";
                if (latest != null) {
                    if (latest.pickup_task != null && latest.pickup_task.id == rowId) {
                        taskName = "Pickup";
                    } else if (latest.delivery_tasks != null) {
                        for (TaskDetailsResponse.Task t : latest.delivery_tasks) {
                            if (t != null && t.id == rowId) {
                                taskName = "Drop " + t.sequence;
                                break;
                            }
                        }
                    }
                }
                if (!activity.isFinishing() && !activity.isDestroyed()) {
                    new androidx.appcompat.app.AlertDialog.Builder(activity)
                            .setTitle("Status Updated")
                            .setMessage("Transaction: " + tx + "\nTask: " + taskName
                                    + "\nStatus: " + (status == null ? "-" : status)
                                    + "\n\n" + (msg == null || msg.trim().isEmpty()
                                    ? "Status changed by the admin" : msg))
                            .setPositiveButton("OK", (d, w) -> { d.dismiss(); refresh(); })
                            .show();
                }
                return;
            }
            refresh();
        }
    };
    BulkRouteScreen(BulkTaskActivity a, long tx, Runnable completed) {
        this.activity=a; this.tx=tx; this.completed=completed;
        a.setContentView(R.layout.activity_bulk_task);
        root=a.findViewById(R.id.bulkCards); header=a.findViewById(R.id.bulkHeader); footer=a.findViewById(R.id.bulkFooter);
        a.<TextView>findViewById(R.id.bulkTx).setText(String.valueOf(tx));
        sheetOverlay=a.findViewById(R.id.bulkSheetOverlay);
        a.findViewById(R.id.bulkScrim).setOnClickListener(v->dismissSheet());
        a.findViewById(R.id.bulkBack).setOnClickListener(v->{if(!dismissSheet())a.finish();});
        handler.postDelayed(tick,4000);
        IntentFilter filter=new IntentFilter(Actions.TASK_REVOKED);
        filter.addAction(Actions.TASK_DETAILS_UPDATED); filter.addAction(Actions.TASK_STATUS_CHANGED);
        LocalBroadcastManager.getInstance(a).registerReceiver(receiver,filter);
    }
    int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
    void close(){if(!closed){closed=true; handler.removeCallbacks(tick); LocalBroadcastManager.getInstance(activity).unregisterReceiver(receiver);}}
    void refresh(){
        if(busy||closed)return; busy=true;
        api.getTaskDetails(AuthPrefs.bearer(activity),tx).enqueue(new Callback<TaskDetailsResponse>(){
            public void onResponse(Call<TaskDetailsResponse> c,Response<TaskDetailsResponse> r){
                busy=false;if(closed)return;
                if(r.isSuccessful()&&r.body()!=null&&r.body().success&&r.body().data!=null) render(r.body().data);
                else error("Unable to load route");
            }
            public void onFailure(Call<TaskDetailsResponse> c,Throwable t){busy=false;if(!closed)error("Network error");}
        });
    }
    boolean dismissSheet(){if(!sheetOpen)return false; sheetOpen=false; sheetOverlay.setVisibility(View.GONE); return true;}
    void openSheet(){sheetOpen=true; sheetOverlay.setVisibility(View.VISIBLE);}
    void error(String message){dismissSheet();root.removeAllViews();footer.removeAllViews();active=null;text(root,message,18);button(root,"Retry",this::refresh);button(root,"Back",activity::finish);}
    void text(LinearLayout parent,String value,int size){TextView v=new TextView(activity);v.setText(value);v.setTextSize(size);v.setTextColor(0xff17352f);v.setPadding(0,dp(5),0,dp(5));parent.addView(v);}
    void button(LinearLayout parent,String label,Runnable action){Button b=new Button(activity);b.setText(label);b.setAllCaps(false);parent.addView(b);b.setOnClickListener(v->{if(!busy&&!closed)action.run();});}
    TextView label(String value,int size,int color,boolean bold){TextView v=new TextView(activity);v.setText(value);v.setTextSize(size);v.setTextColor(color);if(bold)v.setTypeface(null,android.graphics.Typeface.BOLD);return v;}
    android.graphics.drawable.GradientDrawable bg(int color,int radius){android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;}
    LinearLayout line(LinearLayout parent){LinearLayout r=new LinearLayout(activity);r.setGravity(android.view.Gravity.CENTER_VERTICAL);parent.addView(r,new LinearLayout.LayoutParams(-1,-2));return r;}
    void addLine(LinearLayout parent,String value,int size,boolean bold){TextView v=label(value,size,0xff111827,bold);v.setPadding(0,dp(5),0,dp(3));parent.addView(v);}
    void render(TaskDetailsResponse.Data d){
        latest=d;
        if(d.pickup_task==null||d.delivery_tasks==null||d.delivery_tasks.isEmpty()){error("Bulk route details missing");return;}
        boolean picked=TaskDetailsResponse.done(d.pickup_task.task_status);
        if(picked&&d.allDone()){close();completed.run();return;}
        root.removeAllViews(); footer.removeAllViews(); active=null;
        List<TaskDetailsResponse.Task> rows=new ArrayList<>(d.delivery_tasks);rows.removeAll(Collections.singleton(null));rows.sort(Comparator.comparingInt(t->t.sequence));
        int count=0;for(TaskDetailsResponse.Task t:rows)if(TaskDetailsResponse.done(t.task_status))count++;
        LinearLayout progressRow=line(root);progressRow.addView(label("Delivery progress",15,0xff111827,true),new LinearLayout.LayoutParams(0,-2,1));progressRow.addView(label(count+"/"+rows.size()+" completed",14,0xff008577,true));
        ProgressBar progress=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(Math.max(1,rows.size()));progress.setProgress(count);progress.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff008577));progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffd8e3df));LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,dp(6));pp.topMargin=dp(12);root.addView(progress,pp);
        if(!picked)active=d.pickup_task;else {for(TaskDetailsResponse.Task t:rows)if(t.id==selectedId&&!TaskDetailsResponse.done(t.task_status))active=t;if(active==null)for(TaskDetailsResponse.Task t:rows)if(!TaskDetailsResponse.done(t.task_status)){active=t;break;}}
        card(d.pickup_task,"Pickup",true,true);for(TaskDetailsResponse.Task t:rows)card(t,"Drop "+t.sequence,false,picked);
        if(active!=null){
            if(lastShownId!=active.id){lastShownId=active.id;openSheet();}
            showSwipe(active, !picked);
        }else dismissSheet();
    }
    void card(TaskDetailsResponse.Task t,String title,boolean pickup,boolean enabled){
        com.google.android.material.card.MaterialCardView shell=(com.google.android.material.card.MaterialCardView)activity.getLayoutInflater().inflate(pickup?R.layout.item_bulk_pickup:R.layout.item_bulk_delivery,root,false);
        boolean done=TaskDetailsResponse.done(t.task_status),selected=active!=null&&active.id==t.id;
        shell.setStrokeColor(0xffdce3e0);shell.setStrokeWidth(dp(1));root.addView(shell);
        ((TextView)shell.findViewById(R.id.bulkCardTitle)).setText(title);
        String status=done?"Completed":!enabled?"Waiting":safe(t.task_status);if(status.isEmpty())status="Pending";status=status.substring(0,1).toUpperCase(Locale.ROOT)+status.substring(1);
        TextView pill=shell.findViewById(R.id.bulkStatus);pill.setText(status);pill.setBackground(bg(done?0xffdff5e8:"started".equalsIgnoreCase(t.task_status)?0xffffe5d6:0xfff0f1f2,20));
        ((TextView)shell.findViewById(R.id.bulkName)).setText(safe(t.name));((TextView)shell.findViewById(R.id.bulkAddress)).setText(safe(t.address));
        if(!pickup){((TextView)shell.findViewById(R.id.bulkPayment)).setText("Task from Verdi, Payment: "+safe(t.payment_type)+", Order Amount: "+safe(t.order_amount)+" KD");((TextView)shell.findViewById(R.id.bulkOrder)).setText("ORDER ID #"+safe(t.delivery_order_id));}
        shell.findViewById(R.id.bulkCall).setOnClickListener(v->open("tel:"+phone(t.phone),Intent.ACTION_DIAL));shell.findViewById(R.id.bulkWhatsapp).setOnClickListener(v->open("https://wa.me/"+phone(t.phone).replace("+",""),Intent.ACTION_VIEW));shell.findViewById(R.id.bulkDirections).setOnClickListener(v->open("google.navigation:q="+t.lat+","+t.lng,Intent.ACTION_VIEW));
        View continueButton = shell.findViewById(R.id.bulkContinue);
        continueButton.setVisibility(enabled && !done ? View.VISIBLE : View.GONE);
        if (enabled && !done) {
            View.OnClickListener resumeTask = v -> {
                if (!busy && !closed) {
                    selectedId = t.id;
                    openSheet();
                    render(latest);
                }
            };
            shell.setOnClickListener(resumeTask);
            continueButton.setOnClickListener(resumeTask);
        }
    }
    String phone(String raw){String p=safe(raw).replaceAll("[^0-9+]","");return p.length()==8?"+965"+p:p;}
    void showSwipe(TaskDetailsResponse.Task t,boolean pickup){
        LinearLayout top=line(footer);
        ImageView back=new ImageView(activity);back.setImageResource(R.drawable.baseline_arrow_back_3);back.setColorFilter(0xff17352f);back.setContentDescription("Close bottom sheet");back.setPadding(dp(10),dp(10),dp(10),dp(10));top.addView(back,new LinearLayout.LayoutParams(dp(44),dp(44)));back.setOnClickListener(v->dismissSheet());
        top.addView(label(pickup?"Pickup":"Drop "+t.sequence,18,0xff17352f,true),new LinearLayout.LayoutParams(0,-2,1));
        addLine(footer,safe(t.name),15,true);addLine(footer,safe(t.address),14,false);
        LinearLayout contacts=line(footer);contacts.setPadding(0,dp(10),0,dp(14));
        contact(contacts,R.drawable.baseline_local_phone_1,"Call",()->{if(phone(t.phone).isEmpty())toast("Phone not available");else open("tel:"+phone(t.phone),Intent.ACTION_DIAL);});
        contact(contacts,R.drawable.ic_whatsapp,"WhatsApp",()->{if(phone(t.phone).isEmpty())toast("Phone not available");else open("https://wa.me/"+phone(t.phone).replace("+",""),Intent.ACTION_VIEW);});
        contact(contacts,R.drawable.ic_direction,"Directions",()->{try{double lat=Double.parseDouble(t.lat),lng=Double.parseDouble(t.lng);if(!Double.isFinite(lat)||!Double.isFinite(lng)||Math.abs(lat)>90||Math.abs(lng)>180)throw new IllegalArgumentException();try{activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("google.navigation:q="+lat+","+lng)));}catch(Exception e){open("https://www.google.com/maps/dir/?api=1&destination="+lat+","+lng,Intent.ACTION_VIEW);}}catch(Exception e){toast("Coordinates unavailable");}});
        String status=safe(t.task_status).toLowerCase(Locale.ROOT);String next="arrived".equals(status)?"success":"started".equals(status)?"arrived":"started";
        com.ncorti.slidetoact.SlideToActView swipe=new com.ncorti.slidetoact.SlideToActView(activity);swipe.setOuterColor(0xff008577);swipe.setInnerColor(Color.WHITE);
        swipe.setText("success".equals(next)?(pickup?"Complete Pickup":"Complete Delivery"):"arrived".equals(next)?(pickup?"Arrive":"Arrive at Dropoff"):(pickup?"Start Pickup":"Start Delivery"));footer.addView(swipe,new LinearLayout.LayoutParams(-1,-2));
        swipe.setOnSlideCompleteListener(v->{swipe.resetSlider();if(busy||closed)return;if("started".equals(next))update(t,next);else gate(t,next);});
    }
    void contact(LinearLayout row,int res,String title,Runnable action){
        LinearLayout tile=new LinearLayout(activity);tile.setOrientation(LinearLayout.VERTICAL);tile.setGravity(android.view.Gravity.CENTER);tile.setBackground(bg(0xffeaf5f2,10));tile.setPadding(dp(4),dp(10),dp(4),dp(10));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(3),0,dp(3),0);row.addView(tile,lp);
        ImageView icon=new ImageView(activity);icon.setImageResource(res);icon.setColorFilter(0xff008577);tile.addView(icon,new LinearLayout.LayoutParams(dp(24),dp(24)));
        TextView caption=label(title,12,0xff008577,true);caption.setPadding(0,dp(5),0,0);caption.setGravity(android.view.Gravity.CENTER);tile.addView(caption,new LinearLayout.LayoutParams(-1,-2));tile.setContentDescription(title);tile.setOnClickListener(v->{if(!closed&&!busy)action.run();});
    }
    String safe(String s){return s==null?"":s;}
    void icon(LinearLayout row,int res,String label,Runnable action){ImageView v=new ImageView(activity);v.setImageResource(res);v.setContentDescription(label);v.setColorFilter(0xff008577);v.setPadding(dp(6),dp(6),dp(6),dp(6));row.addView(v,new LinearLayout.LayoutParams(dp(32),dp(32)));v.setOnClickListener(x->action.run());}
    void checkArrival(TaskDetailsResponse.Task t){
        if(!activity.hasWindowFocus()||ActivityCompat.checkSelfPermission(activity,Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)return;
        busy=true;
        LocationServices.getFusedLocationProviderClient(activity).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY,null).addOnSuccessListener(loc->{busy=false;if(closed||loc==null||active==null||active.id!=t.id||!activity.hasWindowFocus())return;try{float[] dist=new float[1];Location.distanceBetween(loc.getLatitude(),loc.getLongitude(),Double.parseDouble(t.lat),Double.parseDouble(t.lng),dist);if(dist[0]<=500)update(t,"arrived");}catch(Exception ignored){}}).addOnFailureListener(e->busy=false);
    }
    void open(String uri,String action){try{activity.startActivity(new Intent(action,Uri.parse(uri)));}catch(Exception e){toast("No compatible app");}}
    void toast(String s){Toast.makeText(activity,s,Toast.LENGTH_SHORT).show();}
    void gate(TaskDetailsResponse.Task t,String next){
        // TEMP: 500m validation disabled for testing.
        /*
        if(ActivityCompat.checkSelfPermission(activity,Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(activity,Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED){toast("Location permission required");return;}
        busy=true;
        LocationServices.getFusedLocationProviderClient(activity).getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY,null).addOnSuccessListener(loc->{busy=false;if(closed)return;try{float[] dist=new float[1];if(loc==null){toast("Location unavailable");return;}Location.distanceBetween(loc.getLatitude(),loc.getLongitude(),Double.parseDouble(t.lat),Double.parseDouble(t.lng),dist);if(dist[0]<=500)update(t,next);else toast("You must be within 500 meters");}catch(Exception e){toast("Invalid coordinates");}}).addOnFailureListener(e->{busy=false;toast("Location unavailable");});
        */
        update(t,next);
    }
    void update(TaskDetailsResponse.Task t,String next){
        if(busy||closed||t.id<=0)return;busy=true;
        api.updateTaskStatus(AuthPrefs.bearer(activity),t.id,next).enqueue(new Callback<GenericResponse>(){
            public void onResponse(Call<GenericResponse> c,Response<GenericResponse> r){busy=false;if(closed)return;if(!r.isSuccessful()||r.body()==null||!r.body().success)toast("Status update rejected");refresh();}
            public void onFailure(Call<GenericResponse> c,Throwable e){busy=false;if(!closed){toast("Network error");refresh();}}
        });
    }
}
