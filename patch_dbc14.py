from pathlib import Path

def replace(path, old, new):
    p = Path(path)
    s = p.read_text(encoding="utf-8")
    if s.count(old) != 1:
        raise RuntimeError(f"Unexpected upstream content: {path}: {old}")
    p.write_text(s.replace(old, new), encoding="utf-8")

replace("app/src/main/res/values/strings.xml", '<string name="app_name">Winlator</string>', '<string name="app_name">DBC14 Compatibility Test</string>')
replace("app/src/main/java/com/winlator/container/Container.java", 'DEFAULT_SCREEN_SIZE = "1280x720"', 'DEFAULT_SCREEN_SIZE = "960x540"')
replace("app/src/main/java/com/winlator/box64/Box64Preset.java", 'DEFAULT = PERFORMANCE', 'DEFAULT = STABILITY')
# Keep upstream application ID and paths intact; avoid introducing runtime path regressions.
# Debug signature means this cannot update an officially signed Winlator installation.
p = Path("app/src/main/java/com/winlator/MainActivity.java")
s = p.read_text(encoding="utf-8")
old = 'navigationView.setNavigationItemSelectedListener(this);'
new = old + '''
        navigationView.getMenu().add(0, 910014, 0, "Play DBC14").setOnMenuItemClickListener(item -> {
            playDBC14();
            return true;
        });
'''
assert s.count(old) == 1
s = s.replace(old,new)
anchor = '    @Override\n    protected void attachBaseContext'
assert s.count(anchor) == 1
method = r'''
    private void playDBC14() {
        if (requestAppPermissions()) return;
        if (!com.winlator.xenvironment.RootFS.find(this).isValid()) {
            AppUtils.showToast(this, "Finish initial system installation first.");
            return;
        }
        java.io.File folder = new java.io.File(AppUtils.DIRECTORY_DOWNLOADS, "DBC14");
        java.io.File exe = new java.io.File(folder, "cricket14.exe");
        if (!exe.isFile() || !new java.io.File(folder, "data-0.blobset.pc").isFile()) {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Game files missing")
                .setMessage("Copy your legally installed game folder to Download/DBC14. It must contain cricket14.exe and data-0.blobset.pc.")
                .setPositiveButton("OK", null).show();
            return;
        }
        com.winlator.container.ContainerManager manager = new com.winlator.container.ContainerManager(this);
        java.util.ArrayList<com.winlator.container.Container> containers = manager.getContainers();
        if (containers.isEmpty()) {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Create a container first")
                .setMessage("Use the + button in Containers. Choose Turnip for Adreno, DXVK and Stability. Save the container, then select Play DBC14 again.")
                .setPositiveButton("OK", null).show();
            showFragment(new ContainersFragment());
            return;
        }
        String[] names = new String[containers.size()];
        for (int i=0; i<names.length; i++) names[i] = containers.get(i).getName();
        new androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Select DBC14 container")
            .setItems(names, (dialog, which) -> {
                com.winlator.container.Container selected = containers.get(which);
                boolean mapped = false;
                for (com.winlator.container.Drive drive : selected.drivesIterator()) {
                    if (drive.path.equals(AppUtils.DIRECTORY_DOWNLOADS)) mapped = true;
                }
                if (!mapped) {
                    AppUtils.showToast(this, "Map a drive to Download in container settings first.");
                    return;
                }
                Intent launch = new Intent(this, XServerDisplayActivity.class);
                launch.putExtra("container_id", selected.id);
                launch.putExtra("exec_path", exe.getAbsolutePath());
                drawerLayout.closeDrawer(GravityCompat.START);
                startActivity(launch);
            }).show();
    }

'''
s=s.replace(anchor,method+anchor)
p.write_text(s,encoding="utf-8")
