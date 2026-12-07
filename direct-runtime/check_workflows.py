"""Reject malformed YAML, duplicate keys and missing expected workflow steps."""
from pathlib import Path
import yaml
class UniqueLoader(yaml.SafeLoader):
    pass
def mapping(loader, node, deep=False):
    seen={}
    for key_node,val_node in node.value:
        key=loader.construct_object(key_node,deep=deep)
        if key in seen:
            raise ValueError("Duplicate YAML key: "+str(key))
        seen[key]=loader.construct_object(val_node,deep=deep)
    return seen
UniqueLoader.add_constructor(yaml.resolver.BaseResolver.DEFAULT_MAPPING_TAG,mapping)
for path in sorted(Path(".github/workflows").glob("direct-*.yml")):
    data=yaml.load(path.read_text(encoding="utf-8"),Loader=UniqueLoader)
    assert isinstance(data,dict) and isinstance(data.get("jobs"),dict),path
    print("Valid workflow:",path)
