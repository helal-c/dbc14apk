package com.dbc14.direct;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.net.Uri;
import android.widget.*;
import android.view.View;

/** SAF import, without broad storage permissions. The user supplies a legal PC copy. */
public final class DirectGameImportActivity extends Activity {
    private static final int PICK=8420;
    private TextView status;private Button select;private boolean busy;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(32,24,32,24);
        status=new TextView(this);
        try{status.setText("Current game: "+DirectGameFiles.current(this).arch+"\nImporting replaces only the private game copy; career profile is kept.");}
        catch(Exception e){status.setText("Choose a ZIP of your own installed Don Bradman Cricket 14 PC game. The app does not supply game files or bypass activation.");}
        select=new Button(this);select.setText("Choose game ZIP");
        select.setOnClickListener(v->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),PICK));
        panel.addView(status);panel.addView(select);setContentView(panel);
    }
    @Override protected void onActivityResult(int r,int result,Intent data){
        super.onActivityResult(r,result,data);
        if(r!=PICK||result!=RESULT_OK||data==null||data.getData()==null||busy)return;
        Uri uri=data.getData();busy=true;select.setEnabled(false);status.setText("Checking and importing...");
        new Thread(()->{
            String report;
            try{report=DirectGameFiles.importZip(this,uri,s->runOnUiThread(()->{if(!isDestroyed())status.setText(s);}));}
            catch(Exception e){report="Import failed: "+e.getMessage();}
            String message=report;runOnUiThread(()->{busy=false;if(!isDestroyed()){status.setText(message);select.setEnabled(true);}});
        },"direct-game-import").start();
    }
    @Override public void onBackPressed(){if(!busy)super.onBackPressed();else Toast.makeText(this,"Game import is still active",Toast.LENGTH_SHORT).show();}
}
