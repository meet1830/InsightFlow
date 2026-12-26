import { AccountPage } from "@/app/AccountPage";
import { ConnectionStatus } from "@/app/layout/ConnectionStatus";
import { useConnectivity } from "@/lib/connectivity/useConnectivity";

export function App() {
  const connection = useConnectivity();
  return <AccountPage health={<ConnectionStatus {...connection} />} />;
}
